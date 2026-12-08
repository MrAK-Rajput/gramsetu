"""Public Gram Panchayat tenant discovery endpoints."""

from fastapi import APIRouter, Request, status

from app.auth.schemas import TenantSummary
from app.repositories.auth_repo import TenantRepository

router = APIRouter(tags=["tenants"])


@router.get("/tenants", response_model=list[TenantSummary], status_code=status.HTTP_200_OK)
async def list_tenants(request: Request) -> list[TenantSummary]:
    """List active Gram Panchayat tenants for onboarding selection."""
    tenant_repo: TenantRepository = request.app.state.tenant_repo
    tenants = await tenant_repo.list_active()
    return [
        TenantSummary(
            id=tenant.id,
            name=tenant.name,
            district=tenant.district,
            state=tenant.state,
            languages=tenant.languages,
            created_at=tenant.created_at,
        )
        for tenant in tenants
    ]
