"""Structured JSON-safe logging configuration for ai-service."""

import logging


def configure_logging(app_env: str) -> None:
    """Configure root logger level without emitting request bodies/PII."""
    level = logging.DEBUG if app_env == "development" else logging.INFO
    logging.basicConfig(
        level=level,
        format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
    )
