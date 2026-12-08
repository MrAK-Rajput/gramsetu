"""RFC 9457 Problem Details error models and FastAPI exception handlers."""

from fastapi import FastAPI, HTTPException, Request, status
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse


class ProblemDetailError(Exception):
    """Domain/infrastructure error rendered as RFC 9457 problem+json."""

    def __init__(
        self,
        *,
        status_code: int,
        title: str,
        detail: str,
        error_type: str = "about:blank",
    ) -> None:
        super().__init__(detail)
        self.status_code = status_code
        self.title = title
        self.detail = detail
        self.error_type = error_type


def problem_response(
    *,
    status_code: int,
    title: str,
    detail: str,
    instance: str,
    error_type: str = "about:blank",
) -> JSONResponse:
    """Build a consistent RFC 9457 Problem Details JSON response."""
    return JSONResponse(
        status_code=status_code,
        media_type="application/problem+json",
        content={
            "type": error_type,
            "title": title,
            "status": status_code,
            "detail": detail,
            "instance": instance,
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
        )

    @app.exception_handler(HTTPException)
    async def handle_http_exception(request: Request, exc: HTTPException) -> JSONResponse:
        detail = exc.detail if isinstance(exc.detail, str) else "Request failed"
        return problem_response(
            status_code=exc.status_code,
            title="HTTP Error",
            detail=detail,
            instance=str(request.url.path),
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
        )
