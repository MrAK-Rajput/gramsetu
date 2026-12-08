"""Liveness and readiness health check endpoints."""

from fastapi import APIRouter, Request, status
from pydantic import BaseModel

from app.core.db import DatabaseManager
from app.core.errors import ProblemDetailError

router = APIRouter(tags=["health"])


class HealthResponse(BaseModel):
    """Response schema for `/v1/healthz`."""

    status: str


class ReadinessResponse(BaseModel):
    """Response schema for `/v1/readyz`."""

    status: str
    database: str


@router.get("/healthz", response_model=HealthResponse, status_code=status.HTTP_200_OK)
async def healthz() -> HealthResponse:
    """Return process liveness status without external dependencies."""
    return HealthResponse(status="ok")


@router.get("/readyz", response_model=ReadinessResponse, status_code=status.HTTP_200_OK)
async def readyz(request: Request) -> ReadinessResponse:
    """Verify PostgreSQL connectivity before accepting traffic."""
    db_manager: DatabaseManager = request.app.state.db_manager
    try:
        await db_manager.check_connectivity()
    except Exception as exc:
        raise ProblemDetailError(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            title="Service Unavailable",
            detail="Database connectivity check failed.",
            error_type="https://gramsetu.local/problems/database-unavailable",
        ) from exc

    return ReadinessResponse(status="ready", database="ok")
