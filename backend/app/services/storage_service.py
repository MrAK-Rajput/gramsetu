"""S3-compatible AWS Signature V4 presigned URL service using Python standard library."""

import asyncio
import hashlib
import hmac
from datetime import UTC, datetime
from urllib.error import HTTPError
from urllib.parse import quote, urlsplit
from urllib.request import Request, urlopen

from app.core.config import Settings


def _sign(key: bytes, message: str) -> bytes:
    return hmac.new(key, message.encode("utf-8"), hashlib.sha256).digest()


def _signing_key(secret_key: str, date_stamp: str, region: str) -> bytes:
    k_date = _sign(("AWS4" + secret_key).encode("utf-8"), date_stamp)
    k_region = _sign(k_date, region)
    k_service = _sign(k_region, "s3")
    return _sign(k_service, "aws4_request")


class ObjectStorageService:
    """Generates S3/MinIO Signature V4 presigned PUT/GET URLs without external SDK overhead."""

    def __init__(self, settings: Settings) -> None:
        self._endpoint_base = settings.object_storage_endpoint.rstrip("/")
        self._public_base = settings.object_storage_public_url.rstrip("/")
        self._bucket = settings.object_storage_bucket
        self._access_key = settings.object_storage_access_key
        self._secret_key = settings.object_storage_secret_key
        self._region = settings.object_storage_region
        self._default_ttl = settings.media_presign_ttl_seconds

    def presign_put(
        self,
        *,
        object_key: str,
        content_type: str,
        expires_in_seconds: int | None = None,
    ) -> str:
        """Create a SigV4 presigned PUT URL binding Content-Type and Host headers."""
        return self._presign(
            method="PUT",
            object_key=object_key,
            content_type=content_type,
            expires_in=expires_in_seconds or self._default_ttl,
        )

    def presign_get(
        self,
        *,
        object_key: str,
        expires_in_seconds: int | None = None,
    ) -> str:
        """Create a SigV4 presigned GET URL to fetch/verify uploaded objects."""
        return self._presign(
            method="GET",
            object_key=object_key,
            content_type=None,
            expires_in=expires_in_seconds or self._default_ttl,
        )

    async def put_object(
        self,
        *,
        object_key: str,
        data: bytes,
        content_type: str,
    ) -> None:
        """Upload raw bytes to internal object storage endpoint using a presigned PUT URL."""
        internal_url = self._presign(
            method="PUT",
            object_key=object_key,
            content_type=content_type,
            expires_in=300,
            base_url=self._endpoint_base,
        )
        req = Request(
            internal_url,
            data=data,
            headers={"Content-Type": content_type},
            method="PUT",
        )

        def _send() -> None:
            with urlopen(req, timeout=5.0) as resp:  # noqa: S310
                if resp.status < 200 or resp.status >= 300:
                    raise OSError(f"Object storage PUT failed with status {resp.status}")

        await asyncio.to_thread(_send)

    async def get_object_bytes(self, *, object_key: str) -> bytes:
        """Download raw bytes from internal object storage endpoint via presigned GET."""
        internal_url = self._presign(
            method="GET",
            object_key=object_key,
            content_type=None,
            expires_in=300,
            base_url=self._endpoint_base,
        )
        req = Request(internal_url, method="GET")

        def _fetch() -> bytes:
            with urlopen(req, timeout=8.0) as resp:  # noqa: S310
                if resp.status < 200 or resp.status >= 300:
                    raise OSError(f"Object storage GET failed with status {resp.status}")
                return bytes(resp.read())

        return await asyncio.to_thread(_fetch)

    def presign_delete(
        self,
        *,
        object_key: str,
        expires_in_seconds: int = 300,
        base_url: str | None = None,
    ) -> str:
        """Create a SigV4 presigned DELETE URL for TTL cleanup of unreferenced uploads."""
        return self._presign(
            method="DELETE",
            object_key=object_key,
            content_type=None,
            expires_in=expires_in_seconds,
            base_url=base_url,
        )

    async def delete_object(self, *, object_key: str) -> None:
        """Delete an object from internal storage endpoint, ignoring 404 Already Deleted."""
        internal_url = self.presign_delete(
            object_key=object_key,
            expires_in_seconds=300,
            base_url=self._endpoint_base,
        )
        req = Request(internal_url, method="DELETE")

        def _send() -> None:
            try:
                with urlopen(req, timeout=5.0) as resp:  # noqa: S310
                    if resp.status not in (200, 202, 204):
                        raise OSError(f"Object storage DELETE failed with status {resp.status}")
            except HTTPError as exc:
                if exc.code != 404:
                    raise OSError(f"Object storage DELETE failed with status {exc.code}") from exc

        await asyncio.to_thread(_send)

    def _presign(
        self,
        *,
        method: str,
        object_key: str,
        content_type: str | None,
        expires_in: int,
        base_url: str | None = None,
    ) -> str:
        now = datetime.now(UTC)
        amz_date = now.strftime("%Y%m%dT%H%M%SZ")
        date_stamp = now.strftime("%Y%m%d")
        scope = f"{date_stamp}/{self._region}/s3/aws4_request"

        target_base = (base_url or self._public_base).rstrip("/")
        parsed = urlsplit(target_base)
        host_header = parsed.netloc
        endpoint_path = parsed.path.rstrip("/")
        canonical_uri = (
            f"{endpoint_path}/{self._bucket}/{quote(object_key.lstrip('/'), safe='/')}"
        )

        if content_type is not None:
            signed_headers = "content-type;host"
            canonical_headers = f"content-type:{content_type}\nhost:{host_header}\n"
        else:
            signed_headers = "host"
            canonical_headers = f"host:{host_header}\n"

        params = {
            "X-Amz-Algorithm": "AWS4-HMAC-SHA256",
            "X-Amz-Credential": f"{self._access_key}/{scope}",
            "X-Amz-Date": amz_date,
            "X-Amz-Expires": str(expires_in),
            "X-Amz-SignedHeaders": signed_headers,
        }
        canonical_query = "&".join(
            f"{quote(k, safe='')}={quote(v, safe='')}" for k, v in sorted(params.items())
        )
        canonical_request = "\n".join(
            [
                method,
                canonical_uri,
                canonical_query,
                canonical_headers,
                signed_headers,
                "UNSIGNED-PAYLOAD",
            ]
        )
        canonical_hash = hashlib.sha256(canonical_request.encode("utf-8")).hexdigest()
        string_to_sign = "\n".join(["AWS4-HMAC-SHA256", amz_date, scope, canonical_hash])
        signing_key = _signing_key(self._secret_key, date_stamp, self._region)
        signature = hmac.new(
            signing_key, string_to_sign.encode("utf-8"), hashlib.sha256
        ).hexdigest()
        target_origin = f"{parsed.scheme}://{parsed.netloc}"
        return f"{target_origin}{canonical_uri}?{canonical_query}&X-Amz-Signature={signature}"
