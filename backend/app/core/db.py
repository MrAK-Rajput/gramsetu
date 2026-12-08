"""Async SQLAlchemy engine, session factory, and connectivity check."""

from collections.abc import AsyncIterator

from sqlalchemy import text
from sqlalchemy.ext.asyncio import (
    AsyncEngine,
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)


class DatabaseManager:
    """Manages the async SQLAlchemy engine and session lifecycle."""

    def __init__(self, database_url: str) -> None:
        self.engine: AsyncEngine = create_async_engine(
            database_url,
            pool_pre_ping=True,
        )
        self.session_factory: async_sessionmaker[AsyncSession] = async_sessionmaker(
            bind=self.engine,
            expire_on_commit=False,
        )

    async def check_connectivity(self) -> None:
        """Execute a lightweight query to confirm PostgreSQL connectivity."""
        async with self.engine.connect() as conn:
            await conn.execute(text("SELECT 1"))

    async def get_session(self) -> AsyncIterator[AsyncSession]:
        """Yield an async database session."""
        async with self.session_factory() as session:
            yield session

    async def dispose(self) -> None:
        """Dispose connection pool resources cleanly on shutdown."""
        await self.engine.dispose()
