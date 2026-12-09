"""Scheme metadata & corpus verification endpoints (/v1/schemes, /v1/admin/documents)."""

from typing import Annotated
from uuid import UUID

from fastapi import APIRouter, Depends, Request, status

from app.auth.dependencies import require_roles
from app.auth.roles import ALL_ROLES, OFFICIAL_ROLES, VERIFIER_ROLES, Role
from app.auth.schemas import AuthContext
from app.schemas.scheme import (
    SchemeDocumentCreateRequest,
    SchemeDocumentListResponse,
    SchemeDocumentResponse,
    SchemeDocumentVerifyRequest,
)
from app.services.scheme_service import SchemeService

router = APIRouter(tags=["schemes"])


def get_scheme_service(request: Request) -> SchemeService:
    """Resolve SchemeService backed by application.state.scheme_repo."""
    return SchemeService(scheme_repo=request.app.state.scheme_repo)


@router.get("/schemes", response_model=SchemeDocumentListResponse)
async def list_schemes(
    _auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[SchemeService, Depends(get_scheme_service)],
    sector: str | None = None,
    language: str | None = None,
) -> SchemeDocumentListResponse:
    """List verified official scheme metadata documents (available to all roles incl. guest)."""
    return await service.list_public_schemes(sector=sector, language=language)


@router.get("/schemes/{scheme_id}", response_model=SchemeDocumentResponse)
async def get_scheme(
    scheme_id: UUID,
    _auth: Annotated[AuthContext, Depends(require_roles(*ALL_ROLES))],
    service: Annotated[SchemeService, Depends(get_scheme_service)],
) -> SchemeDocumentResponse:
    """Fetch metadata and link for one verified scheme document."""
    return await service.get_public_scheme(scheme_id=scheme_id)


@router.get("/admin/documents", response_model=SchemeDocumentListResponse)
async def list_admin_documents(
    _auth: Annotated[
        AuthContext,
        Depends(require_roles(*OFFICIAL_ROLES, Role.VERIFIER)),
    ],
    service: Annotated[SchemeService, Depends(get_scheme_service)],
    status_filter: str | None = None,
    sector: str | None = None,
) -> SchemeDocumentListResponse:
    """List pending, verified, and retired corpus documents for staff review."""
    return await service.list_admin_documents(status_filter=status_filter, sector=sector)


@router.post(
    "/admin/documents",
    response_model=SchemeDocumentResponse,
    status_code=status.HTTP_201_CREATED,
)
async def create_admin_document(
    payload: SchemeDocumentCreateRequest,
    auth: Annotated[
        AuthContext,
        Depends(require_roles(*OFFICIAL_ROLES, Role.VERIFIER)),
    ],
    service: Annotated[SchemeService, Depends(get_scheme_service)],
) -> SchemeDocumentResponse:
    """Create a pending RAG corpus source document (requires verifier approval before live use)."""
    return await service.create_pending_document(auth=auth, payload=payload)


@router.post("/admin/documents/{doc_id}/verify", response_model=SchemeDocumentResponse)
async def verify_admin_document(
    doc_id: UUID,
    payload: SchemeDocumentVerifyRequest,
    auth: Annotated[AuthContext, Depends(require_roles(*VERIFIER_ROLES))],
    service: Annotated[SchemeService, Depends(get_scheme_service)],
) -> SchemeDocumentResponse:
    """Approve or retire a corpus source document (verifier or admin roles ONLY)."""
    return await service.verify_document(auth=auth, doc_id=doc_id, payload=payload)
