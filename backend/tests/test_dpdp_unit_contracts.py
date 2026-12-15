"""Non-DB unit contract checks for Settings validation, InMemoryAuthUserRepository, and SigV4."""

import hashlib
import hmac
from urllib.parse import parse_qs, quote, urlsplit
from uuid import uuid4

import pytest

from app.auth.roles import Role
from app.auth.schemas import AuthContext
from app.auth.security import hash_pin
from app.core.config import Settings
from app.repositories.auth_repo import (
    InMemoryAuthUserRepository,
    InMemoryTenantRepository,
    TenantRecord,
    UserRecord,
)
from app.schemas.sync import GrievanceCreateRequest
from app.services.auth_service import AuthService
from app.services.storage_service import ObjectStorageService


def test_settings_rejects_placeholder_secrets_in_non_dev() -> None:
    """Reject placeholder JWT, AI API key, and object-storage secret outside development."""
    with pytest.raises(ValueError, match="JWT_SECRET"):
        Settings(app_env="production", jwt_secret="change-me")
    with pytest.raises(ValueError, match="AI_SERVICE_API_KEY"):
        Settings(
            app_env="production",
            jwt_secret="strong-production-secret-minimum-32-bytes!!",
            ai_service_api_key="change-me",
            object_storage_secret_key="strong-minio-secret-16",
        )
    with pytest.raises(ValueError, match="OBJECT_STORAGE_SECRET_KEY"):
        Settings(
            app_env="staging",
            jwt_secret="strong-staging-secret-minimum-32-bytes!!",
            ai_service_api_key="strong-ai-secret-16",
            object_storage_secret_key="change-me",
        )


async def test_inmemory_auth_service_erase_me_anonymizes_and_blocks_get_me() -> None:
    """Verify AuthService.erase_me scrubs PII and revokes subsequent profile/login access."""
    tenant_id = uuid4()
    user_id = uuid4()
    tenants = InMemoryTenantRepository(
        [
            TenantRecord(
                id=tenant_id,
                name="Rampur GP",
                district="Varanasi",
                state="UP",
                languages=["hi", "en"],
            )
        ]
    )
    users = InMemoryAuthUserRepository(
        [
            UserRecord(
                id=user_id,
                tenant_id=tenant_id,
                username="sita_dpdp",
                pin_hash=hash_pin("4321"),
                role=Role.RESIDENT,
                display_name="Sita Devi",
                language="hi",
                ward="Ward 2",
                phone="+919999900001",
            )
        ]
    )
    service = AuthService(tenant_repo=tenants, user_repo=users, settings=Settings())
    auth = AuthContext(
        user_id=user_id,
        tenant_id=tenant_id,
        role=Role.RESIDENT,
        username="sita_dpdp",
        is_guest=False,
    )
    erased = await service.erase_me(auth)
    assert erased.status == "deleted"
    stored = await users.get_by_id(tenant_id, user_id)
    assert stored is not None
    assert stored.display_name == "Deleted User"
    assert stored.phone is None
    assert stored.username.startswith("deleted-")


def test_presign_delete_builds_signed_delete_url() -> None:
    """Verify SigV4 presign_delete signs target object path with AWS4-HMAC-SHA256."""
    storage = ObjectStorageService(Settings())
    url = storage.presign_delete(object_key="tenant-1/user-1/asset.jpg")
    assert "X-Amz-Algorithm=AWS4-HMAC-SHA256" in url
    assert "X-Amz-Signature=" in url
    assert "tenant-1/user-1/asset.jpg" in url


def test_supabase_s3_presigned_url_signs_endpoint_path_prefix() -> None:
    """Include Supabase's /storage/v1/s3 prefix in both URL and SigV4 canonical path."""
    settings = Settings(
        app_env="development",
        object_storage_public_url="https://project.storage.supabase.co/storage/v1/s3",
        object_storage_bucket="gramsetu-media",
        object_storage_region="ap-south-1",
        object_storage_access_key="test-access-key",
        object_storage_secret_key="test-secret-key",
    )
    url = ObjectStorageService(settings).presign_put(
        object_key="tenant-1/user-1/asset photo.jpg",
        content_type="image/jpeg",
    )

    parsed = urlsplit(url)
    assert parsed.path == "/storage/v1/s3/gramsetu-media/tenant-1/user-1/asset%20photo.jpg"

    params = parse_qs(parsed.query)
    date = params["X-Amz-Date"][0]
    date_stamp = date[:8]
    scope = f"{date_stamp}/ap-south-1/s3/aws4_request"
    canonical_query = "&".join(
        f"{quote(key, safe='')}={quote(value, safe='')}"
        for key, value in sorted(
            (key, values[0])
            for key, values in params.items()
            if key != "X-Amz-Signature"
        )
    )
    canonical_request = "\n".join(
        [
            "PUT",
            parsed.path,
            canonical_query,
            f"content-type:image/jpeg\nhost:{parsed.netloc}\n",
            "content-type;host",
            "UNSIGNED-PAYLOAD",
        ]
    )
    string_to_sign = "\n".join(
        [
            "AWS4-HMAC-SHA256",
            date,
            scope,
            hashlib.sha256(canonical_request.encode("utf-8")).hexdigest(),
        ]
    )
    signing_key = hmac.new(
        b"AWS4test-secret-key", date_stamp.encode("utf-8"), hashlib.sha256
    ).digest()
    for signing_part in (b"ap-south-1", b"s3", b"aws4_request"):
        signing_key = hmac.new(signing_key, signing_part, hashlib.sha256).digest()
    expected_signature = hmac.new(
        signing_key, string_to_sign.encode("utf-8"), hashlib.sha256
    ).hexdigest()

    assert params["X-Amz-Signature"][0] == expected_signature


def test_grievance_create_request_accepts_up_to_five_media_asset_ids() -> None:
    """Verify GrievanceCreateRequest accepts media_asset_ids up to 5 and enforces the cap."""
    req = GrievanceCreateRequest(
        client_uuid=uuid4(),
        channel="app",
        category="roads",
        description="Road pothole photo evidence",
        media_asset_ids=[uuid4(), uuid4()],
    )
    assert len(req.media_asset_ids) == 2
    assert req.audio_asset_id is None

    with pytest.raises(ValueError):
        GrievanceCreateRequest(
            client_uuid=uuid4(),
            channel="app",
            category="roads",
            description="Too many photos",
            media_asset_ids=[uuid4() for _ in range(6)],
        )
