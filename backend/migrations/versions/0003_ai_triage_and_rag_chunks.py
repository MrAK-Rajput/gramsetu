"""Add AI triage, SLA/assignee/cluster columns, embedding_model, scheme chunks, and feedback log.

Revision ID: 0003_ai_triage_and_rag_chunks
Revises: 0002_grievance_media_assets
Create Date: 2026-12-14 23:59:00+00:00
"""

from collections.abc import Sequence

import sqlalchemy as sa
from alembic import op
from sqlalchemy.dialects import postgresql

revision: str = "0003_ai_triage_and_rag_chunks"
down_revision: str | Sequence[str] | None = "0002_grievance_media_assets"
branch_labels: str | Sequence[str] | None = None
depends_on: str | Sequence[str] | None = None


def upgrade() -> None:
    """Apply Phase 9 AI triage, SLA auto-routing, embedding model & Postgres RAG schema."""
    op.add_column(
        "grievance",
        sa.Column(
            "assignee_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("user.id", ondelete="SET NULL"),
            nullable=True,
        ),
    )
    op.add_column("grievance", sa.Column("urgency_score", sa.Integer(), nullable=True))
    op.add_column(
        "grievance",
        sa.Column("sla_due_at", sa.DateTime(timezone=True), nullable=True),
    )
    op.add_column(
        "grievance",
        sa.Column(
            "cluster_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("grievance.id", ondelete="SET NULL"),
            nullable=True,
        ),
    )
    op.add_column(
        "grievance",
        sa.Column(
            "triage_metadata_json",
            postgresql.JSONB(astext_type=sa.Text()),
            nullable=True,
        ),
    )
    op.create_index(
        "ix_grievance_tenant_priority_sla",
        "grievance",
        ["tenant_id", "priority", "sla_due_at"],
        unique=False,
    )
    op.create_index(
        "ix_grievance_tenant_assignee",
        "grievance",
        ["tenant_id", "assignee_id", "status"],
        unique=False,
    )

    op.add_column(
        "grievance_embedding",
        sa.Column(
            "embedding_model",
            sa.String(length=64),
            nullable=False,
            server_default="local-bilingual-h768",
        ),
    )
    op.create_index(
        "ix_grievance_embedding_tenant_model",
        "grievance_embedding",
        ["tenant_id", "embedding_model"],
        unique=False,
    )

    op.create_table(
        "scheme_document_chunk",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True, nullable=False),
        sa.Column(
            "doc_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("scheme_document.id", ondelete="CASCADE"),
            nullable=False,
        ),
        sa.Column("chunk_index", sa.Integer(), nullable=False),
        sa.Column("passage_ref", sa.String(length=80), nullable=False),
        sa.Column("heading", sa.String(length=240), nullable=True),
        sa.Column("content_text", sa.Text(), nullable=False),
        sa.Column("content_sha256", sa.String(length=64), nullable=False),
        sa.Column("language", sa.String(length=10), nullable=False),
        sa.Column("sector", sa.String(length=64), nullable=False),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.func.now(),
        ),
        sa.UniqueConstraint("doc_id", "chunk_index", name="uq_scheme_chunk_doc_idx"),
    )
    op.create_index(
        "ix_scheme_chunk_sector_lang",
        "scheme_document_chunk",
        ["sector", "language"],
        unique=False,
    )

    op.create_table(
        "ai_feedback_event",
        sa.Column("id", postgresql.UUID(as_uuid=True), primary_key=True, nullable=False),
        sa.Column(
            "tenant_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("gram_panchayat.id", ondelete="RESTRICT"),
            nullable=False,
        ),
        sa.Column(
            "grievance_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("grievance.id", ondelete="SET NULL"),
            nullable=True,
        ),
        sa.Column(
            "actor_id",
            postgresql.UUID(as_uuid=True),
            sa.ForeignKey("user.id", ondelete="SET NULL"),
            nullable=True,
        ),
        sa.Column("entity_type", sa.String(length=48), nullable=False),
        sa.Column("predicted_json", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("corrected_json", postgresql.JSONB(astext_type=sa.Text()), nullable=False),
        sa.Column("redacted_text", sa.Text(), nullable=False),
        sa.Column(
            "created_at",
            sa.DateTime(timezone=True),
            nullable=False,
            server_default=sa.func.now(),
        ),
    )
    op.create_index(
        "ix_ai_feedback_tenant_created",
        "ai_feedback_event",
        ["tenant_id", "created_at"],
        unique=False,
    )


def downgrade() -> None:
    """Revert Phase 9 AI triage and RAG chunk tables/columns."""
    op.drop_index("ix_ai_feedback_tenant_created", table_name="ai_feedback_event")
    op.drop_table("ai_feedback_event")

    op.drop_index("ix_scheme_chunk_sector_lang", table_name="scheme_document_chunk")
    op.drop_table("scheme_document_chunk")

    op.drop_index("ix_grievance_embedding_tenant_model", table_name="grievance_embedding")
    op.drop_column("grievance_embedding", "embedding_model")

    op.drop_index("ix_grievance_tenant_assignee", table_name="grievance")
    op.drop_index("ix_grievance_tenant_priority_sla", table_name="grievance")
    op.drop_column("grievance", "triage_metadata_json")
    op.drop_column("grievance", "cluster_id")
    op.drop_column("grievance", "sla_due_at")
    op.drop_column("grievance", "urgency_score")
    op.drop_column("grievance", "assignee_id")
