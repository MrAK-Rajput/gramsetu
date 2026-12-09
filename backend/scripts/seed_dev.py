"""CLI entrypoint to load synthetic Hindi+English GramSetu seed data into PostgreSQL."""

import argparse
import asyncio
from pathlib import Path

from app.core.config import get_settings
from app.core.db import DatabaseManager
from app.services.seed_loader import seed_database_from_dir


async def _main(seed_dir: Path | None) -> None:
    settings = get_settings()
    manager = DatabaseManager(settings.database_url)
    try:
        summary = await seed_database_from_dir(manager.session_factory, seed_dir=seed_dir)
        print(f"Seed complete: {summary}")
    finally:
        await manager.dispose()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Seed synthetic GramSetu development database.")
    parser.add_argument("--seed-dir", type=Path, default=None)
    args = parser.parse_args()
    asyncio.run(_main(args.seed_dir))
