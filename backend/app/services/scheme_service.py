"""Service layer for public scheme browsing and RAG corpus verification."""

from uuid import UUID

from fastapi import status

from app.auth.schemas import AuthContext
from app.core.errors import ProblemDetailError
from app.repositories.scheme_repo import SqlAlchemySchemeRepository
from app.schemas.scheme import (
    SchemeDocumentCreateRequest,
    SchemeDocumentListResponse,
    SchemeDocumentResponse,
    SchemeDocumentVerifyRequest,
)


class SchemeService:
    """Coordinates verified scheme queries and verifier-only corpus approvals."""

    def __init__(self, scheme_repo: SqlAlchemySchemeRepository) -> None:
        self._scheme_repo = scheme_repo

    async def list_public_schemes(
        self,
        *,
        sector: str | None = None,
        language: str | None = None,
    ) -> SchemeDocumentListResponse:
        """Return verified scheme documents visible to residents and guests."""
        return await self._scheme_repo.list_public_schemes(sector=sector, language=language)

    async def get_public_scheme(self, *, scheme_id: UUID) -> SchemeDocumentResponse:
        """Return details for a single verified scheme document."""
        return await self._scheme_repo.get_public_scheme(scheme_id=scheme_id)

    async def list_admin_documents(
        self,
        *,
        status_filter: str | None = None,
        sector: str | None = None,
    ) -> SchemeDocumentListResponse:
        """Return all corpus documents for official, verifier, and admin review."""
        return await self._scheme_repo.list_admin_documents(
            status_filter=status_filter,
            sector=sector,
        )

    async def create_pending_document(
        self,
        *,
        auth: AuthContext,
        payload: SchemeDocumentCreateRequest,
    ) -> SchemeDocumentResponse:
        """Submit a new candidate scheme document into pending moderation."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Staff account required",
                detail="Authenticated staff user ID is required.",
                error_type="forbidden",
            )
        return await self._scheme_repo.create_pending_document(
            tenant_id=auth.tenant_id,
            actor_id=auth.user_id,
            payload=payload,
        )

    async def verify_document(
        self,
        *,
        auth: AuthContext,
        doc_id: UUID,
        payload: SchemeDocumentVerifyRequest,
    ) -> SchemeDocumentResponse:
        """Approve or retire a corpus document as verifier or admin."""
        if auth.user_id is None:
            raise ProblemDetailError(
                status_code=status.HTTP_403_FORBIDDEN,
                title="Verifier account required",
                detail="Authenticated verifier user ID is required.",
                error_type="forbidden",
            )
        return await self._scheme_repo.verify_document(
            tenant_id=auth.tenant_id,
            verifier_id=auth.user_id,
            doc_id=doc_id,
            payload=payload,
        )
