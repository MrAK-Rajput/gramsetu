"""Async background & on-demand worker processing pending voice grievances."""

import base64
import logging
from datetime import UTC, datetime
from uuid import UUID, uuid4

from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.models.core import Department, Grievance, GrievanceEmbedding, GrievanceEvent, MediaAsset
from app.services.ai_client import AiServiceClient
from app.services.classifier_service import recommended_department_name
from app.services.routing_service import compute_routing_decision
from app.services.storage_service import ObjectStorageService

logger = logging.getLogger(__name__)


async def process_pending_voice_grievances(
    *,
    session_factory: async_sessionmaker[AsyncSession],
    ai_client: AiServiceClient,
    storage_service: ObjectStorageService,
    tenant_id: UUID | None = None,
    limit: int = 10,
) -> int:
    """Transcribe PENDING voice grievances from object storage and re-run triage + routing."""
    processed = 0
    async with session_factory() as session:
        stmt = select(Grievance).where(
            Grievance.transcript_status == "PENDING",
            Grievance.audio_asset_id.is_not(None),
        )
        if tenant_id is not None:
            stmt = stmt.where(Grievance.tenant_id == tenant_id)
        stmt = stmt.order_by(Grievance.created_at.asc()).limit(limit)
        grievances = (await session.scalars(stmt)).all()

        for grievance in grievances:
            if grievance.audio_asset_id is None:
                continue
            asset = await session.scalar(
                select(MediaAsset).where(
                    MediaAsset.id == grievance.audio_asset_id,
                    MediaAsset.tenant_id == grievance.tenant_id,
                )
            )
            if asset is None:
                grievance.transcript_status = "FAILED"
                processed += 1
                continue

            try:
                audio_bytes = await storage_service.get_object_bytes(object_key=asset.object_key)
                audio_b64 = base64.b64encode(audio_bytes).decode("ascii")
            except Exception as exc:  # noqa: BLE001
                logger.warning("Failed fetching voice asset %s: %s", asset.id, exc)
                continue

            asr = await ai_client.transcribe_audio(
                audio_base64=audio_b64,
                language="hi",
                mime=asset.mime,
            )
            if asr is None or not asr.text.strip():
                continue

            transcript_clean = asr.text.strip()
            combined_text = (
                f"{grievance.description}\n[Voice Transcript ({asr.language})]: {transcript_clean}"
                if transcript_clean not in grievance.description
                else grievance.description
            )
            grievance.description = combined_text[:4000]
            grievance.transcript_status = "COMPLETED"

            triage = await ai_client.triage_grievance(grievance.description, channel="voice")
            emb_pair = await ai_client.embed_text_with_model(grievance.description)
            emb_vec = emb_pair[0] if emb_pair else None
            emb_model = emb_pair[1] if emb_pair else None

            if grievance.category == "auto" and triage is not None:
                grievance.category = triage.category
                target_dept = recommended_department_name(triage.category)
                dept_id = await session.scalar(
                    select(Department.id).where(
                        Department.tenant_id == grievance.tenant_id,
                        Department.name == target_dept,
                    )
                )
                if dept_id is not None:
                    grievance.department_id = dept_id

            now = datetime.now(UTC)
            routing = await compute_routing_decision(
                session,
                tenant_id=grievance.tenant_id,
                description=grievance.description,
                channel=grievance.channel,
                resolved_category=grievance.category,
                department_id=grievance.department_id,
                latitude=None,
                longitude=None,
                triage_result=triage,
                embedding_vector=emb_vec,
                embedding_model=emb_model,
                now=now,
            )
            grievance.priority = routing.priority
            grievance.urgency_score = routing.urgency_score
            grievance.sla_due_at = routing.sla_due_at
            grievance.triage_metadata_json = routing.triage_metadata
            if grievance.status == "SUBMITTED" and routing.auto_assigned and routing.assignee_id:
                grievance.assignee_id = routing.assignee_id
                grievance.status = "ASSIGNED"
            grievance.updated_at = now

            if emb_vec is not None and emb_model:
                existing_emb = await session.scalar(
                    select(GrievanceEmbedding).where(
                        GrievanceEmbedding.grievance_id == grievance.id
                    )
                )
                if existing_emb is not None:
                    existing_emb.vector = emb_vec
                    existing_emb.embedding_model = emb_model
                else:
                    session.add(
                        GrievanceEmbedding(
                            grievance_id=grievance.id,
                            tenant_id=grievance.tenant_id,
                            embedding_model=emb_model,
                            vector=emb_vec,
                        )
                    )

            session.add(
                GrievanceEvent(
                    id=uuid4(),
                    tenant_id=grievance.tenant_id,
                    grievance_id=grievance.id,
                    from_status=grievance.status,
                    to_status=grievance.status,
                    actor_id=grievance.reporter_id,
                    note=(
                        f"Voice audio transcribed via {asr.provider} ({asr.language}) & re-triaged"
                    ),
                    created_at=now,
                )
            )
            processed += 1

        if processed > 0:
            await session.commit()
    return processed
