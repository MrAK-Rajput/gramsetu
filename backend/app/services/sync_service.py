"""Business logic for idempotent grievance submission and batch synchronization."""

import base64
import binascii
import json
from datetime import datetime
from uuid import UUID

from fastapi import status
from pydantic import ValidationError

from app.auth.roles import AUTHENTICATED_ROLES, GRIEVANCE_FILER_ROLES, Role
from app.auth.schemas import AuthContext
from app.core.errors import ProblemDetailError
from app.repositories.inspection_repo import SqlAlchemyInspectionRepository
from app.repositories.sync_repo import SqlAlchemySyncRepository
from app.schemas.inspection import InspectionReportCreateRequest
from app.schemas.sync import (
    ConsentCreateRequest,
    DeltaChangesResponse,
    DeltaResource,
    GrievanceCreateRequest,
    GrievanceCreateResponse,
    SyncBatchRequest,
    SyncBatchResponse,
    SyncBatchResultItem,
)
from app.services.ai_client import (
    AiClassificationPrediction,
    AiServiceClient,
    AiTriageResult,
)

PUBLIC_DELTA_RESOURCES: frozenset[str] = frozenset(
    {"notices", "directory", "works", "schemes", "feeds"}
)
FIELD_TASK_ROLES: frozenset[Role] = frozenset({Role.FIELD_WORKER, Role.OFFICIAL, Role.ADMIN})


def encode_delta_cursor(updated_at: datetime, entity_id: UUID) -> str:
    """Encode an opaque base64url cursor from `(updated_at, id)`."""
    raw = json.dumps({"ts": updated_at.isoformat(), "id": str(entity_id)}).encode("utf-8")
    return base64.urlsafe_b64encode(raw).decode("ascii")


def decode_delta_cursor(cursor: str) -> tuple[datetime, UUID]:
    """Decode and validate an opaque delta cursor token."""
    try:
        decoded = base64.urlsafe_b64decode(cursor.encode("ascii"))
        obj = json.loads(decoded.decode("utf-8"))
        ts = datetime.fromisoformat(str(obj["ts"]))
        entity_id = UUID(str(obj["id"]))
        if ts.tzinfo is None:
            raise ValueError("cursor timestamp missing timezone")
        return ts, entity_id
    except (binascii.Error, UnicodeDecodeError, json.JSONDecodeError, KeyError, ValueError) as exc:
        raise ProblemDetailError(
            status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
            title="Invalid Sync Cursor",
            detail="The provided sync cursor token is malformed.",
            error_type="https://gramsetu.local/problems/invalid-sync-cursor",
        ) from exc


def parse_idempotency_key(raw_header: str | None) -> UUID:
    """Validate required Idempotency-Key header as a UUID."""
    if raw_header is None or not raw_header.strip():
        raise ProblemDetailError(
            status_code=status.HTTP_400_BAD_REQUEST,
            title="Missing Idempotency Key",
            detail="Idempotency-Key header with a client UUIDv7 is required.",
            error_type="https://gramsetu.local/problems/missing-idempotency-key",
        )
    try:
        return UUID(raw_header.strip())
    except ValueError as exc:
        raise ProblemDetailError(
            status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
            title="Invalid Idempotency Key",
            detail="Idempotency-Key header must be a valid UUID.",
            error_type="https://gramsetu.local/problems/invalid-idempotency-key",
        ) from exc


class SyncService:
    """Service coordinating idempotent writes backed by sync_receipt."""

    def __init__(
        self,
        sync_repo: SqlAlchemySyncRepository,
        ai_client: AiServiceClient | None = None,
        inspection_repo: SqlAlchemyInspectionRepository | None = None,
    ) -> None:
        self._sync_repo = sync_repo
        self._ai_client = ai_client
        self._inspection_repo = inspection_repo

    async def _enrich_with_ai(
        self, payload: GrievanceCreateRequest
    ) -> tuple[
        AiClassificationPrediction | None,
        AiTriageResult | None,
        list[float] | None,
        str,
    ]:
        if self._ai_client is None:
            return None, None, None, "local-bilingual-h768"

        triage_res = await self._ai_client.triage_grievance(
            payload.description,
            channel=payload.channel,
        )
        ml_pred = (
            await self._ai_client.classify_grievance(payload.description)
            if triage_res is None and payload.category.strip().lower() == "auto"
            else None
        )
        emb_pair = await self._ai_client.embed_text_with_model(payload.description)
        if emb_pair is not None:
            embedding_vec, embedding_model = emb_pair
        else:
            embedding_vec, embedding_model = None, "local-bilingual-h768"
        return ml_pred, triage_res, embedding_vec, embedding_model

    async def submit_grievance(
        self,
        *,
        auth: AuthContext,
        idempotency_key: UUID,
        payload: GrievanceCreateRequest,
    ) -> tuple[GrievanceCreateResponse, bool]:
        """Submit or replay an idempotent citizen/Sahayak grievance creation."""
        if auth.user_id is None or auth.role not in GRIEVANCE_FILER_ROLES:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Only resident and sahayak accounts can submit grievances.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )
        if payload.client_uuid != idempotency_key:
            raise ProblemDetailError(
                status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                title="Idempotency Key Mismatch",
                detail="Idempotency-Key header must match payload client_uuid.",
                error_type="https://gramsetu.local/problems/idempotency-key-mismatch",
            )
        ml_pred, triage_res, embedding_vec, embedding_model = await self._enrich_with_ai(payload)
        return await self._sync_repo.create_grievance_idempotent(
            tenant_id=auth.tenant_id,
            actor_id=auth.user_id,
            is_sahayak=auth.role == Role.SAHAYAK,
            payload=payload,
            ml_prediction=ml_pred,
            triage_result=triage_res,
            embedding_vector=embedding_vec,
            embedding_model=embedding_model,
        )

    async def process_batch(
        self,
        *,
        auth: AuthContext,
        batch_idempotency_key: UUID,
        request: SyncBatchRequest,
    ) -> tuple[SyncBatchResponse, bool]:
        """Process an idempotent batch of offline outbox items."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Forbidden",
                detail="Authenticated user context is required for batch sync.",
                error_type="https://gramsetu.local/problems/forbidden-role",
            )

        existing_batch = await self._sync_repo.get_receipt(
            tenant_id=auth.tenant_id,
            client_uuid=batch_idempotency_key,
        )
        if existing_batch is not None:
            return SyncBatchResponse.model_validate(existing_batch.response_json), True

        results: list[SyncBatchResultItem] = []
        for item in request.items:
            if item.entity_type == "grievance":
                if auth.role not in GRIEVANCE_FILER_ROLES:
                    raise ProblemDetailError(
                        status_code=status.HTTP_403_FORBIDDEN,
                        title="Forbidden",
                        detail="Only resident and sahayak accounts can sync grievances.",
                        error_type="https://gramsetu.local/problems/forbidden-role",
                    )
                grievance_req = self._parse_grievance_item(item.client_uuid, item.payload)
                ml_pred, triage_res, embedding_vec, embedding_model = await self._enrich_with_ai(
                    grievance_req
                )
                created, replayed = await self._sync_repo.create_grievance_idempotent(
                    tenant_id=auth.tenant_id,
                    actor_id=auth.user_id,
                    is_sahayak=auth.role == Role.SAHAYAK,
                    payload=grievance_req,
                    ml_prediction=ml_pred,
                    triage_result=triage_res,
                    embedding_vector=embedding_vec,
                    embedding_model=embedding_model,
                )
                results.append(
                    SyncBatchResultItem(
                        client_uuid=created.client_uuid,
                        entity_type="grievance",
                        server_id=created.id,
                        replayed=replayed,
                        server_tracking_id=created.tracking_id,
                        created_at=created.created_at,
                    )
                )
            elif item.entity_type == "inspection_report":
                if auth.role not in FIELD_TASK_ROLES or self._inspection_repo is None:
                    raise ProblemDetailError(
                        status_code=status.HTTP_403_FORBIDDEN,
                        title="Forbidden",
                        detail="Only field workers and officials can sync inspection reports.",
                        error_type="https://gramsetu.local/problems/forbidden-role",
                    )
                report_req = self._parse_inspection_report_item(item.client_uuid, item.payload)
                report_res, replayed = await self._inspection_repo.submit_report_idempotent(
                    tenant_id=auth.tenant_id,
                    author_id=auth.user_id,
                    role=auth.role,
                    payload=report_req,
                )
                results.append(
                    SyncBatchResultItem(
                        client_uuid=report_res.client_uuid,
                        entity_type="inspection_report",
                        server_id=report_res.id,
                        replayed=replayed,
                        server_tracking_id=report_res.task_status,
                        created_at=report_res.created_at,
                    )
                )
            else:
                consent_req = self._parse_consent_item(item.client_uuid, item.payload)
                consent_res, replayed = await self._sync_repo.create_consent_idempotent(
                    tenant_id=auth.tenant_id,
                    actor_id=auth.user_id,
                    payload=consent_req,
                )
                results.append(
                    SyncBatchResultItem(
                        client_uuid=consent_res.client_uuid,
                        entity_type="consent",
                        server_id=consent_res.id,
                        replayed=replayed,
                        server_tracking_id=None,
                        created_at=consent_res.created_at,
                    )
                )

        batch_response = SyncBatchResponse(results=results)
        await self._sync_repo.store_batch_receipt(
            tenant_id=auth.tenant_id,
            batch_uuid=batch_idempotency_key,
            response_json=batch_response.model_dump(mode="json"),
        )
        return batch_response, False

    def _parse_grievance_item(
        self,
        item_uuid: UUID,
        raw_payload: dict[str, object],
    ) -> GrievanceCreateRequest:
        merged = {**raw_payload, "client_uuid": str(item_uuid)}
        try:
            return GrievanceCreateRequest.model_validate(merged)
        except ValidationError as exc:
            raise ProblemDetailError(
                status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                title="Invalid Batch Item",
                detail=f"Invalid grievance batch item {item_uuid}: {exc.errors()[0]['msg']}",
                error_type="https://gramsetu.local/problems/invalid-batch-item",
            ) from exc

    def _parse_consent_item(
        self,
        item_uuid: UUID,
        raw_payload: dict[str, object],
    ) -> ConsentCreateRequest:
        merged = {**raw_payload, "client_uuid": str(item_uuid)}
        try:
            return ConsentCreateRequest.model_validate(merged)
        except ValidationError as exc:
            raise ProblemDetailError(
                status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                title="Invalid Batch Item",
                detail=f"Invalid consent batch item {item_uuid}: {exc.errors()[0]['msg']}",
                error_type="https://gramsetu.local/problems/invalid-batch-item",
            ) from exc

    def _parse_inspection_report_item(
        self,
        item_uuid: UUID,
        raw_payload: dict[str, object],
    ) -> InspectionReportCreateRequest:
        merged = {**raw_payload, "client_uuid": str(item_uuid)}
        try:
            return InspectionReportCreateRequest.model_validate(merged)
        except ValidationError as exc:
            raise ProblemDetailError(
                status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
                title="Invalid Batch Item",
                detail=(
                    f"Invalid inspection_report batch item {item_uuid}: {exc.errors()[0]['msg']}"
                ),
                error_type="https://gramsetu.local/problems/invalid-batch-item",
            ) from exc

    async def get_delta_changes(
        self,
        *,
        auth: AuthContext,
        resource: DeltaResource,
        cursor: str | None,
        limit: int,
    ) -> DeltaChangesResponse:
        """Authorize resource access and fetch delta changes after `cursor`."""
        if resource not in PUBLIC_DELTA_RESOURCES:
            if auth.role not in AUTHENTICATED_ROLES:
                raise ProblemDetailError(
                    status_code=status.HTTP_403_FORBIDDEN,
                    title="Forbidden",
                    detail="Guest accounts can only sync public community resources.",
                    error_type="https://gramsetu.local/problems/forbidden-role",
                )
            if resource == "inspection_tasks" and auth.role not in FIELD_TASK_ROLES:
                raise ProblemDetailError(
                    status_code=status.HTTP_403_FORBIDDEN,
                    title="Forbidden",
                    detail="Only field workers and officials can sync inspection tasks.",
                    error_type="https://gramsetu.local/problems/forbidden-role",
                )

        cursor_ts: datetime | None = None
        cursor_id: UUID | None = None
        if cursor is not None:
            cursor_ts, cursor_id = decode_delta_cursor(cursor)

        items, has_more, server_time = await self._sync_repo.fetch_delta_changes(
            tenant_id=auth.tenant_id,
            user_id=auth.user_id,
            role=auth.role,
            resource=resource,
            cursor_ts=cursor_ts,
            cursor_id=cursor_id,
            limit=limit,
        )
        next_cursor = encode_delta_cursor(items[-1].updated_at, items[-1].id) if items else cursor
        return DeltaChangesResponse(
            resource=resource,
            cursor=next_cursor,
            has_more=has_more,
            server_time=server_time,
            items=items,
        )
