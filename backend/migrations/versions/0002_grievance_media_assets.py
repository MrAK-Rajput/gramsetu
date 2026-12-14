"""Add media_asset_ids JSONB array to grievance table.

Revision ID: 0002_grievance_media_assets
Revises: 0001_core_schema
Create Date: 2026-12-14 00:00:00+00:00
"""

from collections.abc import Sequence

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision: str = "0002_grievance_media_assets"
down_revision: str | Sequence[str] | None = "0001_core_schema"
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    """Add non-null JSONB media_asset_ids list column with empty array default."""
    op.add_column(
        "grievance",
        sa.Column(
            "media_asset_ids",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=False,
            server_default=sa.text("'[]'::jsonb"),
        ),
    )


def downgrade() -> None:
    """Drop media_asset_ids column from grievance table."""
    op.drop_column("grievance", "media_asset_ids")
