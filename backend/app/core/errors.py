"""RFC 9457 Problem Details error models and FastAPI exception handlers."""

import re

from fastapi import FastAPI, HTTPException, Request, status
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse


def _derive_error_code(error_type: str, fallback: str = "ERROR") -> str:
    slug = error_type.rstrip("/").rsplit("/", 1)[-1].strip()
    if not slug or slug == "about:blank":
        return fallback
    cleaned = re.sub(r"[^A-Za-z0-9]+", "_", slug).strip("_").upper()
    return cleaned or fallback


class ProblemDetailError(Exception):
    """Domain/infrastructure error rendered as RFC 9457 problem+json."""

    def __init__(
        self,
        *,
        status_code: int,
        title: str,
        detail: str,
        error_type: str = "about:blank",
        error_code: str | None = None,
    ) -> None:
        super().__init__(detail)
        self.status_code = status_code
        self.title = title
        self.detail = detail
        self.error_type = error_type
        self.error_code = error_code or _derive_error_code(
            error_type, fallback=f"HTTP_{status_code}"
        )


def problem_response(
    *,
    status_code: int,
    title: str,
    detail: str,
    instance: str,
    error_type: str = "about:blank",
    error_code: str | None = None,
) -> JSONResponse:
    """Build a consistent RFC 9457 Problem Details JSON response with `error_code`."""
    resolved_code = error_code or _derive_error_code(error_type, fallback=f"HTTP_{status_code}")
    return JSONResponse(
        status_code=status_code,
        media_type="application/problem+json",
        content={
            "type": error_type,
            "title": title,
            "status": status_code,
            "detail": detail,
            "instance": instance,
            "error_code": resolved_code,
        },
    )


def register_exception_handlers(app: FastAPI) -> None:
    """Attach consistent problem-detail exception handlers to the app."""

    @app.exception_handler(ProblemDetailError)
    async def handle_problem_error(request: Request, exc: ProblemDetailError) -> JSONResponse:
        return problem_response(
            status_code=exc.status_code,
            title=exc.title,
            detail=exc.detail,
            instance=str(request.url.path),
            error_type=exc.error_type,
            error_code=exc.error_code,
        )

    @app.exception_handler(HTTPException)
    async def handle_http_exception(request: Request, exc: HTTPException) -> JSONResponse:
        detail = exc.detail if isinstance(exc.detail, str) else "Request failed"
        return problem_response(
            status_code=exc.status_code,
            title="HTTP Error",
            detail=detail,
            instance=str(request.url.path),
            error_code=f"HTTP_{exc.status_code}",
        )

    @app.exception_handler(RequestValidationError)
    async def handle_validation_error(
        request: Request, exc: RequestValidationError
    ) -> JSONResponse:
        return problem_response(
            status_code=status.HTTP_422_UNPROCESSABLE_CONTENT,
            title="Validation Error",
            detail=f"{len(exc.errors())} validation error(s) in request",
            instance=str(request.url.path),
            error_type="https://gramsetu.local/problems/validation-error",
            error_code="VALIDATION_ERROR",
        )
