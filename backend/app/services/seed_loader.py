"""Idempotent synthetic seed loader reading bilingual GP datasets from data/seed/."""

import hashlib
import json
from dataclasses import dataclass
from datetime import UTC, datetime, timedelta
from pathlib import Path
from typing import Any
from uuid import UUID, uuid4

from geoalchemy2.elements import WKTElement
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.security import hash_pin
from app.models.core import (
    Department,
    DirectoryEntry,
    GramPanchayat,
    Grievance,
    GrievanceEvent,
    InspectionTask,
    Notice,
    PublicFeedCache,
    PublicWork,
    ResidentProfile,
    SchemeDocument,
    SchemeDocumentChunk,
    SyncReceipt,
    User,
)


@dataclass(frozen=True)
class SeedSummary:
    """Counts of newly inserted vs already-existing seed records."""

    panchayats: int
    departments: int
    users: int
    notices: int
    directory_entries: int
    public_works: int
    feeds: int
    grievances: int
    inspection_tasks: int


def default_seed_dir() -> Path:
    """Resolve `<repo-root>/data/seed` relative to the backend package."""
    return Path(__file__).resolve().parents[3] / "data" / "seed"


def _load_json(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8"))


async def seed_database_from_dir(
    session_factory: async_sessionmaker[AsyncSession],
    seed_dir: Path | None = None,
) -> SeedSummary:
    """Load synthetic Hindi+English seed data idempotently into PostgreSQL+PostGIS."""
    resolved_dir = seed_dir or default_seed_dir()
    if not resolved_dir.is_dir():
        raise FileNotFoundError(f"Seed directory not found: {resolved_dir}")

    now = datetime.now(UTC)
    panchayats_data: list[dict[str, Any]] = _load_json(resolved_dir / "panchayats.json")
    departments_data: list[dict[str, Any]] = _load_json(resolved_dir / "departments.json")
    users_data: list[dict[str, Any]] = _load_json(resolved_dir / "users.json")
    notices_data: list[dict[str, Any]] = _load_json(resolved_dir / "notices.json")
    directory_data: list[dict[str, Any]] = _load_json(resolved_dir / "directory.json")
    works_data: list[dict[str, Any]] = _load_json(resolved_dir / "works.json")
    feeds_data: list[dict[str, Any]] = _load_json(resolved_dir / "feeds_and_charter.json")
    grievance_bundle: dict[str, Any] = _load_json(resolved_dir / "grievances.json")
    grievances_data: list[dict[str, Any]] = grievance_bundle.get("grievances", [])
    tasks_data: list[dict[str, Any]] = grievance_bundle.get("inspection_tasks", [])

    async with session_factory() as session:
        counts = {
            "panchayats": await _seed_panchayats(session, panchayats_data),
            "departments": await _seed_departments(session, departments_data),
            "users": await _seed_users(session, users_data),
            "notices": await _seed_notices(session, notices_data, now),
            "directory_entries": await _seed_directory(session, directory_data, now),
            "public_works": await _seed_works(session, works_data, now),
            "feeds": await _seed_feeds(session, feeds_data, now),
            "grievances": await _seed_grievances(session, grievances_data, now),
            "inspection_tasks": await _seed_inspection_tasks(session, tasks_data, now),
        }
        await _seed_default_rag_corpus(session, resolved_dir.parent / "rag-corpus", now)
        await session.commit()

    return SeedSummary(**counts)


async def _seed_default_rag_corpus(session: AsyncSession, corpus_dir: Path, now: datetime) -> None:
    """Seed default Water & Sanitation verified corpus documents + chunks into Postgres."""
    corpus_file = corpus_dir / "water_sanitation_corpus.json"
    if not corpus_file.is_file():
        return
    docs_data = _load_json(corpus_file)
    documents = docs_data if isinstance(docs_data, list) else docs_data.get("documents", [])
    for doc in documents:
        doc_id = UUID(str(doc["doc_id"]))
        if await session.get(SchemeDocument, doc_id) is not None:
            continue
        status_val = str(doc.get("status", "pending")).lower()
        verified_at = (
            datetime.fromisoformat(str(doc["verified_at"])) if doc.get("verified_at") else None
        )
        pub_at = (
            datetime.fromisoformat(str(doc["published_at"])) if doc.get("published_at") else None
        )
        session.add(
            SchemeDocument(
                id=doc_id,
                title=str(doc["title"])[:240],
                source_url=str(doc["url"])[:512],
                publisher=str(doc.get("publisher", "Ministry of Jal Shakti"))[:160],
                published_at=pub_at,
                verified_at=verified_at,
                verified_by=None,
                language=str(doc.get("language", "en"))[:10],
                sector=str(doc.get("sector", "water_sanitation"))[:64],
                status=status_val,
                updated_at=now,
            )
        )
        await session.flush()
        for idx, passage in enumerate(doc.get("passages", []), start=1):
            text = str(passage.get("text", "")).strip()
            if not text:
                continue
            sha = hashlib.sha256(text.encode("utf-8")).hexdigest()
            session.add(
                SchemeDocumentChunk(
                    id=uuid4(),
                    doc_id=doc_id,
                    chunk_index=idx,
                    passage_ref=str(passage.get("passage_ref", f"{doc_id.hex[:8]}-p{idx}"))[:80],
                    heading=None,
                    content_text=text,
                    content_sha256=sha,
                    language=str(doc.get("language", "en"))[:10],
                    sector=str(doc.get("sector", "water_sanitation"))[:64],
                    created_at=now,
                )
            )


async def _seed_panchayats(session: AsyncSession, rows: list[dict[str, Any]]) -> int:
    inserted = 0
    for row in rows:
        gp_id = UUID(str(row["id"]))
        if await session.get(GramPanchayat, gp_id) is not None:
            continue
        wkt = row.get("geo_boundary_wkt")
        session.add(
            GramPanchayat(
                id=gp_id,
                name=str(row["name"]),
                district=str(row["district"]),
                state=str(row["state"]),
                languages=[str(lang) for lang in row["languages"]],
                geo_boundary=str(wkt) if wkt else None,
                is_active=bool(row.get("is_active", True)),
            )
        )
        inserted += 1
    await session.flush()
    return inserted


async def _seed_departments(session: AsyncSession, rows: list[dict[str, Any]]) -> int:
    inserted = 0
    for row in rows:
        dept_id = UUID(str(row["id"]))
        if await session.get(Department, dept_id) is not None:
            continue
        session.add(
            Department(
                id=dept_id,
                tenant_id=UUID(str(row["tenant_id"])),
                name=str(row["name"]),
                contact=str(row["contact"]),
            )
        )
        inserted += 1
    await session.flush()
    return inserted


async def _seed_users(session: AsyncSession, rows: list[dict[str, Any]]) -> int:
    inserted = 0
    for row in rows:
        user_id = UUID(str(row["id"]))
        tenant_id = UUID(str(row["tenant_id"]))
        username = str(row["username"]).strip().lower()
        existing = (
            await session.execute(
                select(User).where(User.tenant_id == tenant_id, User.username == username)
            )
        ).scalar_one_or_none()
        if existing is not None:
            continue
        session.add(
            User(
                id=user_id,
                tenant_id=tenant_id,
                username=username,
                pin_hash=hash_pin(str(row["pin"])),
                role=str(row["role"]),
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=user_id,
                tenant_id=tenant_id,
                display_name=str(row["display_name"]),
                language=str(row.get("language", "hi")),
                ward=str(row["ward"]) if row.get("ward") else None,
            )
        )
        inserted += 1
    await session.flush()
    return inserted


async def _seed_notices(session: AsyncSession, rows: list[dict[str, Any]], now: datetime) -> int:
    inserted = 0
    for row in rows:
        notice_id = UUID(str(row["id"]))
        if await session.get(Notice, notice_id) is not None:
            continue
        publish_offset = float(row.get("publish_offset_hours", 0))
        expires_offset = row.get("expires_offset_hours")
        publish_at = now + timedelta(hours=publish_offset)
        expires_at = (
            now + timedelta(hours=float(expires_offset)) if expires_offset is not None else None
        )
        session.add(
            Notice(
                id=notice_id,
                tenant_id=UUID(str(row["tenant_id"])),
                category=str(row["category"]),
                title=str(row["title"]),
                title_en=row.get("title_en"),
                title_hi=row.get("title_hi"),
                body=str(row["body"]),
                body_en=row.get("body_en"),
                body_hi=row.get("body_hi"),
                publish_at=publish_at,
                expires_at=expires_at,
                status=str(row.get("status", "published")),
                created_at=publish_at,
                updated_at=publish_at,
            )
        )
        inserted += 1
    return inserted


async def _seed_directory(session: AsyncSession, rows: list[dict[str, Any]], now: datetime) -> int:
    inserted = 0
    for row in rows:
        entry_id = UUID(str(row["id"]))
        if await session.get(DirectoryEntry, entry_id) is not None:
            continue
        lat, lon = row.get("latitude"), row.get("longitude")
        point = (
            WKTElement(f"POINT({float(lon)} {float(lat)})", srid=4326)
            if lat is not None and lon is not None
            else None
        )
        session.add(
            DirectoryEntry(
                id=entry_id,
                tenant_id=UUID(str(row["tenant_id"])),
                name=str(row["name"]),
                role_type=str(row["role_type"]),
                contact=str(row["contact"]),
                location=point,
                updated_at=now,
            )
        )
        inserted += 1
    return inserted


async def _seed_works(session: AsyncSession, rows: list[dict[str, Any]], now: datetime) -> int:
    inserted = 0
    for row in rows:
        work_id = UUID(str(row["id"]))
        if await session.get(PublicWork, work_id) is not None:
            continue
        lat, lon = row.get("latitude"), row.get("longitude")
        point = (
            WKTElement(f"POINT({float(lon)} {float(lat)})", srid=4326)
            if lat is not None and lon is not None
            else None
        )
        session.add(
            PublicWork(
                id=work_id,
                tenant_id=UUID(str(row["tenant_id"])),
                title=str(row["title"]),
                status=str(row["status"]),
                budget_text=str(row["budget_text"]),
                location=point,
                updated_at=now,
            )
        )
        inserted += 1
    return inserted


async def _seed_feeds(session: AsyncSession, rows: list[dict[str, Any]], now: datetime) -> int:
    inserted = 0
    for row in rows:
        feed_id = UUID(str(row["id"]))
        if await session.get(PublicFeedCache, feed_id) is not None:
            continue
        session.add(
            PublicFeedCache(
                id=feed_id,
                tenant_id=UUID(str(row["tenant_id"])),
                source_type=str(row["source_type"]),
                payload_json=dict(row["payload_json"]),
                fetched_at=now,
                expires_at=now + timedelta(days=7),
            )
        )
        inserted += 1
    return inserted


async def _seed_grievances(session: AsyncSession, rows: list[dict[str, Any]], now: datetime) -> int:
    inserted = 0
    for row in rows:
        g_id = UUID(str(row["id"]))
        if await session.get(Grievance, g_id) is not None:
            continue
        tenant_id = UUID(str(row["tenant_id"]))
        client_uuid = UUID(str(row["client_uuid"]))
        reporter_id = UUID(str(row["reporter_id"]))
        lat, lon = row.get("latitude"), row.get("longitude")
        point = (
            WKTElement(f"POINT({float(lon)} {float(lat)})", srid=4326)
            if lat is not None and lon is not None
            else None
        )
        grievance = Grievance(
            id=g_id,
            tracking_id=str(row["tracking_id"]),
            client_uuid=client_uuid,
            tenant_id=tenant_id,
            reporter_id=reporter_id,
            department_id=UUID(str(row["department_id"])) if row.get("department_id") else None,
            channel=str(row["channel"]),
            category=str(row["category"]),
            description=str(row["description"]),
            location=point,
            status=str(row.get("status", "SUBMITTED")),
            priority=str(row.get("priority", "normal")),
            created_at=now,
            updated_at=now,
        )
        session.add(grievance)
        await session.flush()
        session.add(
            GrievanceEvent(
                id=uuid4(),
                tenant_id=tenant_id,
                grievance_id=g_id,
                from_status=None,
                to_status=grievance.status,
                actor_id=reporter_id,
                note="Synthetic seed grievance",
                created_at=now,
            )
        )
        session.add(
            SyncReceipt(
                id=uuid4(),
                tenant_id=tenant_id,
                client_uuid=client_uuid,
                entity_type="grievance",
                server_id=g_id,
                response_json={
                    "id": str(g_id),
                    "client_uuid": str(client_uuid),
                    "tracking_id": grievance.tracking_id,
                    "tenant_id": str(tenant_id),
                    "status": grievance.status,
                },
                created_at=now,
            )
        )
        inserted += 1
    return inserted


async def _seed_inspection_tasks(
    session: AsyncSession, rows: list[dict[str, Any]], now: datetime
) -> int:
    inserted = 0
    for row in rows:
        task_id = UUID(str(row["id"]))
        if await session.get(InspectionTask, task_id) is not None:
            continue
        lat, lon = row.get("latitude"), row.get("longitude")
        point = (
            WKTElement(f"POINT({float(lon)} {float(lat)})", srid=4326)
            if lat is not None and lon is not None
            else None
        )
        session.add(
            InspectionTask(
                id=task_id,
                tenant_id=UUID(str(row["tenant_id"])),
                assignee_id=UUID(str(row["assignee_id"])),
                title=str(row["title"]),
                location=point,
                checklist_json=dict(row.get("checklist_json", {})),
                status=str(row.get("status", "assigned")),
                updated_at=now,
            )
        )
        inserted += 1
    return inserted
