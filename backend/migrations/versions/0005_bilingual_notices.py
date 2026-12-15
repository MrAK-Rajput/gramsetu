"""Add bilingual title/body columns on notice table and backfill split strings.

Revision ID: 0005_bilingual_notices
Revises: 0004_location_label
Create Date: 2026-12-15 06:00:00+00:00
"""

from collections.abc import Sequence

import sqlalchemy as sa
from alembic import op

revision: str = "0005_bilingual_notices"
down_revision: str | Sequence[str] | None = "0004_location_label"
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    """Add nullable bilingual notice columns and backfill existing rows non-destructively."""
    op.add_column("notice", sa.Column("title_en", sa.String(length=240), nullable=True))
    op.add_column("notice", sa.Column("title_hi", sa.String(length=240), nullable=True))
    op.add_column("notice", sa.Column("body_en", sa.Text(), nullable=True))
    op.add_column("notice", sa.Column("body_hi", sa.Text(), nullable=True))

    # Non-destructive backfill for concatenated seeded notices ("HI / EN" titles).
    op.execute(
        sa.text(
            """
            UPDATE notice
            SET
                title_hi = CASE
                    WHEN position(' / ' in title) > 0 THEN split_part(title, ' / ', 1)
                    ELSE title_hi
                END,
                title_en = CASE
                    WHEN position(' / ' in title) > 0 THEN split_part(title, ' / ', 2)
                    ELSE COALESCE(title_en, title)
                END,
                body_en = COALESCE(body_en, body)
            WHERE title_en IS NULL OR body_en IS NULL
            """
        )
    )


def downgrade() -> None:
    """Drop bilingual notice columns."""
    op.drop_column("notice", "body_hi")
    op.drop_column("notice", "body_en")
    op.drop_column("notice", "title_hi")
    op.drop_column("notice", "title_en")
