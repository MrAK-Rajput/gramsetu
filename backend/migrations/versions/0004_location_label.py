"""Add optional location_label fallback column on grievance table.

Revision ID: 0004_location_label
Revises: 0003_ai_triage_and_rag_chunks
Create Date: 2026-12-15 03:00:00+00:00
"""

from collections.abc import Sequence

import sqlalchemy as sa
from alembic import op

revision: str = "0004_location_label"
down_revision: str | Sequence[str] | None = "0003_ai_triage_and_rag_chunks"
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    """Add optional ward/landmark location_label on grievance."""
    op.add_column(
        "grievance",
        sa.Column("location_label", sa.String(length=160), nullable=True),
    )


def downgrade() -> None:
    """Drop location_label from grievance."""
    op.drop_column("grievance", "location_label")
