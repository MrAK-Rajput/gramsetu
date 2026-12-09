"""PostgreSQL repository for curated scheme documents and verifier audit trails."""

from datetime import UTC, datetime
from typing import Any
from uuid import UUID

from fastapi import status
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.errors import ProblemDetailError
from app.models.core import AuditLog, SchemeDocument
from app.schemas.scheme import (
    SchemeDocumentCreateRequest,
    SchemeDocumentListResponse,
    SchemeDocumentResponse,
    SchemeDocumentVerifyRequest,
)

ACTIVE_SCHEME_STATUSES: tuple[str, ...] = ("verified", "approved")


def _to_response(doc: SchemeDocument) -> SchemeDocumentResponse:
    return SchemeDocumentResponse(
        id=doc.id,
        title=doc.title,
        source_url=doc.source_url,
        publisher=doc.publisher,
        published_at=doc.published_at,
        verified_at=doc.verified_at,
        verified_by=doc.verified_by,
        language=doc.language,
        sector=doc.sector,
        status=doc.status,
        updated_at=doc.updated_at,
    )


def _snapshot(doc: SchemeDocument) -> dict[str, Any]:
    return {
        "id": str(doc.id),
        "title": doc.title,
        "source_url": doc.source_url,
        "publisher": doc.publisher,
        "published_at": doc.published_at.isoformat() if doc.published_at else None,
        "verified_at": doc.verified_at.isoformat() if doc.verified_at else None,
        "verified_by": str(doc.verified_by) if doc.verified_by else None,
        "language": doc.language,
        "sector": doc.sector,
        "status": doc.status,
    }


class SqlAlchemySchemeRepository:
    """Async repository managing verified scheme metadata and verifier workflow audits."""

    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    async def list_public_schemes(
        self,
        *,
        sector: str | None = None,
        language: str | None = None,
    ) -> SchemeDocumentListResponse:
        """List only verified/approved scheme documents visible to citizens and guests."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            stmt = select(SchemeDocument).where(SchemeDocument.status.in_(ACTIVE_SCHEME_STATUSES))
            if sector:
                stmt = stmt.where(SchemeDocument.sector == sector.strip())
            if language:
                stmt = stmt.where(SchemeDocument.language == language.strip().lower())
            stmt = stmt.order_by(
                SchemeDocument.verified_at.desc().nullslast(),
                SchemeDocument.updated_at.desc(),
            )
            docs = (await session.scalars(stmt)).all()
            return SchemeDocumentListResponse(
                items=[_to_response(doc) for doc in docs],
                server_time=now,
            )

    async def get_public_scheme(self, *, scheme_id: UUID) -> SchemeDocumentResponse:
        """Fetch one verified/approved scheme document by ID."""
        async with self._session_factory() as session:
            doc = await session.scalar(
                select(SchemeDocument).where(
                    SchemeDocument.id == scheme_id,
                    SchemeDocument.status.in_(ACTIVE_SCHEME_STATUSES),
                )
            )
            if doc is None:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Scheme not found",
                    detail="Requested verified scheme document was not found.",
                    error_type="scheme_not_found",
                )
            return _to_response(doc)

    async def list_admin_documents(
        self,
        *,
        status_filter: str | None = None,
        sector: str | None = None,
    ) -> SchemeDocumentListResponse:
        """List all corpus documents across pending, verified, and retired states."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            stmt = select(SchemeDocument)
            if status_filter:
                stmt = stmt.where(SchemeDocument.status == status_filter.strip().lower())
            if sector:
                stmt = stmt.where(SchemeDocument.sector == sector.strip())
            stmt = stmt.order_by(SchemeDocument.updated_at.desc(), SchemeDocument.title.asc())
            docs = (await session.scalars(stmt)).all()
            return SchemeDocumentListResponse(
                items=[_to_response(doc) for doc in docs],
                server_time=now,
            )

    async def create_pending_document(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        payload: SchemeDocumentCreateRequest,
    ) -> SchemeDocumentResponse:
        """Submit a new candidate scheme document into pending review status with AuditLog."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            doc = SchemeDocument(
                title=payload.title.strip(),
                source_url=payload.source_url,
                publisher=payload.publisher.strip(),
                published_at=payload.published_at,
                verified_at=None,
                verified_by=None,
                language=payload.language.strip().lower(),
                sector=payload.sector.strip(),
                status="pending",
                updated_at=now,
            )
            session.add(doc)
            await session.flush()
            session.add(
                AuditLog(
                    tenant_id=tenant_id,
                    actor_id=actor_id,
                    action="scheme_document_created",
                    entity_type="scheme_document",
                    entity_id=doc.id,
                    before_json=None,
                    after_json=_snapshot(doc),
                )
            )
            await session.commit()
            await session.refresh(doc)
            return _to_response(doc)

    async def verify_document(
        self,
        *,
        tenant_id: UUID,
        verifier_id: UUID,
        doc_id: UUID,
        payload: SchemeDocumentVerifyRequest,
    ) -> SchemeDocumentResponse:
        """Approve or retire a scheme document as a verifier/admin and log an AuditLog."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            doc = await session.scalar(
                select(SchemeDocument).where(SchemeDocument.id == doc_id)
            )
            if doc is None:
                raise ProblemDetailError(
                    status_code=status.HTTP_404_NOT_FOUND,
                    title="Corpus document not found",
                    detail="Scheme corpus document does not exist.",
                    error_type="scheme_document_not_found",
                )
            before = _snapshot(doc)
            doc.status = payload.decision
            if payload.decision == "verified":
                doc.verified_at = now
                doc.verified_by = verifier_id
            doc.updated_at = now
            after = _snapshot(doc)
            if payload.note:
                after["decision_note"] = payload.note.strip()
            session.add(
                AuditLog(
                    tenant_id=tenant_id,
                    actor_id=verifier_id,
                    action=(
                        "scheme_document_verified"
                        if payload.decision == "verified"
                        else "scheme_document_retired"
                    ),
                    entity_type="scheme_document",
                    entity_id=doc.id,
                    before_json=before,
                    after_json=after,
                )
            )
            await session.commit()
            await session.refresh(doc)
            return _to_response(doc)
