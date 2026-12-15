"""Protect deployment databases from destructive backend integration tests."""

import pytest

from tests.conftest import _resolve_database_url


def test_backend_tests_refuse_a_remote_database(monkeypatch: pytest.MonkeyPatch) -> None:
    """Reject remote DATABASE_URL values because integration fixtures truncate tables."""
    monkeypatch.setenv(
        "DATABASE_URL",
        "postgresql+asyncpg://app:secret@project.supabase.co:5432/postgres",
    )
    monkeypatch.delenv("TEST_DATABASE_URL", raising=False)

    with pytest.raises(RuntimeError, match="refuse non-local databases"):
        _resolve_database_url()


def test_local_test_database_url_takes_precedence(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """Use the explicit local test DB URL rather than a configured deployment URL."""
    test_url = "postgresql+asyncpg://test:test@localhost:5432/gramsetu_test"
    monkeypatch.setenv("DATABASE_URL", "postgresql+asyncpg://app:secret@remote.example/db")
    monkeypatch.setenv("TEST_DATABASE_URL", test_url)

    assert _resolve_database_url() == test_url
