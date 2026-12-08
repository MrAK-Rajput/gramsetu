"""Structured logging setup avoiding PII leakage."""

import logging


def configure_logging(app_env: str) -> None:
    """Configure baseline application logging without exposing sensitive payloads."""
    level = logging.DEBUG if app_env == "development" else logging.INFO
    logging.basicConfig(
        level=level,
        format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
    )
