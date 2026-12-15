"""Async SQLAlchemy repository implementations backed by PostgreSQL."""

from datetime import UTC, datetime
from typing import Any
from uuid import UUID

from fastapi import status
from geoalchemy2 import Geometry
from sqlalchemy import cast, func, select, update
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.core.errors import ProblemDetailError
from app.models.core import (
    AuditLog,
    ConsentLog,
    GramPanchayat,
    Grievance,
    InspectionReport,
    MediaAsset,
    Notice,
    ResidentProfile,
    User,
)
from app.repositories.auth_repo import TenantBbox, TenantRecord, UserRecord


class SqlAlchemyTenantRepository:
    """PostgreSQL-backed repository for Gram Panchayat tenants."""

    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    @staticmethod
    def _to_record(
        row: GramPanchayat,
        min_lat: float | None = None,
        max_lat: float | None = None,
        min_lon: float | None = None,
        max_lon: float | None = None,
    ) -> TenantRecord:
        bbox = (
            TenantBbox(min_lat=min_lat, max_lat=max_lat, min_lon=min_lon, max_lon=max_lon)
            if min_lat is not None
            and max_lat is not None
            and min_lon is not None
            and max_lon is not None
            else None
        )
        return TenantRecord(
            id=row.id,
            name=row.name,
            district=row.district,
            state=row.state,
            languages=list(row.languages),
            is_active=row.is_active,
            bbox=bbox,
            created_at=row.created_at,
        )

    async def list_active(self) -> list[TenantRecord]:
        async with self._session_factory() as session:
            geom = cast(
                GramPanchayat.geo_boundary,
                Geometry(geometry_type="MULTIPOLYGON", srid=4326),
            )
            stmt = (
                select(
                    GramPanchayat,
                    func.ST_YMin(geom),
                    func.ST_YMax(geom),
                    func.ST_XMin(geom),
                    func.ST_XMax(geom),
                )
                .where(GramPanchayat.is_active.is_(True))
                .order_by(GramPanchayat.name.asc())
            )
            rows = (await session.execute(stmt)).all()
            return [self._to_record(row[0], row[1], row[2], row[3], row[4]) for row in rows]

    async def get_by_id(self, tenant_id: UUID) -> TenantRecord | None:
        async with self._session_factory() as session:
            geom = cast(
                GramPanchayat.geo_boundary,
                Geometry(geometry_type="MULTIPOLYGON", srid=4326),
            )
            stmt = select(
                GramPanchayat,
                func.ST_YMin(geom),
                func.ST_YMax(geom),
                func.ST_XMin(geom),
                func.ST_XMax(geom),
            ).where(
                GramPanchayat.id == tenant_id,
                GramPanchayat.is_active.is_(True),
            )
            row = (await session.execute(stmt)).one_or_none()
            return (
                self._to_record(row[0], row[1], row[2], row[3], row[4])
                if row is not None
                else None
            )


class SqlAlchemyAuthUserRepository:
    """PostgreSQL-backed tenant-scoped repository for users and resident profiles."""

    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    @staticmethod
    def _to_record(user: User, profile: ResidentProfile | None) -> UserRecord:
        return UserRecord(
            id=user.id,
            tenant_id=user.tenant_id,
            username=user.username,
            pin_hash=user.pin_hash,
            role=Role(user.role),
            display_name=profile.display_name if profile is not None else user.username,
            language=profile.language if profile is not None else "hi",
            ward=profile.ward if profile is not None else None,
            phone=user.phone,
            status=user.status,
            failed_pin_attempts=user.failed_pin_attempts,
            locked_until=user.locked_until,
        )

    async def get_by_username(self, tenant_id: UUID, username: str) -> UserRecord | None:
        async with self._session_factory() as session:
            stmt = (
                select(User, ResidentProfile)
                .outerjoin(ResidentProfile, ResidentProfile.user_id == User.id)
                .where(User.tenant_id == tenant_id, User.username == username)
            )
            row = (await session.execute(stmt)).first()
            if row is None:
                return None
            return self._to_record(row[0], row[1])

    async def get_by_id(self, tenant_id: UUID, user_id: UUID) -> UserRecord | None:
        async with self._session_factory() as session:
            stmt = (
                select(User, ResidentProfile)
                .outerjoin(ResidentProfile, ResidentProfile.user_id == User.id)
                .where(User.tenant_id == tenant_id, User.id == user_id)
            )
            row = (await session.execute(stmt)).first()
            if row is None:
                return None
            return self._to_record(row[0], row[1])

    async def create_resident(
        self,
        *,
        tenant_id: UUID,
        username: str,
        pin_hash: str,
        display_name: str,
        language: str,
        ward: str | None,
        phone: str | None,
    ) -> UserRecord:
        async with self._session_factory() as session:
            user = User(
                tenant_id=tenant_id,
                username=username,
                pin_hash=pin_hash,
                role=Role.RESIDENT.value,
                phone=phone,
                status="active",
            )
            session.add(user)
            await session.flush()

            profile = ResidentProfile(
                user_id=user.id,
                tenant_id=tenant_id,
                display_name=display_name,
                language=language,
                ward=ward,
            )
            session.add(profile)
            await session.commit()
            await session.refresh(user)
            await session.refresh(profile)
            return self._to_record(user, profile)

    async def update_login_failure(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        failed_attempts: int,
        locked_until: datetime | None,
    ) -> None:
        async with self._session_factory() as session:
            stmt = (
                update(User)
                .where(User.tenant_id == tenant_id, User.id == user_id)
                .values(failed_pin_attempts=failed_attempts, locked_until=locked_until)
            )
            await session.execute(stmt)
            await session.commit()

    async def reset_login_failures(self, *, tenant_id: UUID, user_id: UUID) -> None:
        async with self._session_factory() as session:
            stmt = (
                update(User)
                .where(User.tenant_id == tenant_id, User.id == user_id)
                .values(failed_pin_attempts=0, locked_until=None)
            )
            await session.execute(stmt)
            await session.commit()

    async def update_profile(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        display_name: str | None,
        language: str | None,
        ward: str | None,
    ) -> UserRecord | None:
        async with self._session_factory() as session:
            stmt = (
                select(User, ResidentProfile)
                .outerjoin(ResidentProfile, ResidentProfile.user_id == User.id)
                .where(User.tenant_id == tenant_id, User.id == user_id)
            )
            row = (await session.execute(stmt)).first()
            if row is None:
                return None
            user, profile = row[0], row[1]
            if profile is None:
                profile = ResidentProfile(
                    user_id=user.id,
                    tenant_id=tenant_id,
                    display_name=display_name or user.username,
                    language=language or "hi",
                    ward=ward,
                )
                session.add(profile)
            else:
                if display_name is not None:
                    profile.display_name = display_name
                if language is not None:
                    profile.language = language
                if ward is not None:
                    profile.ward = ward
            await session.commit()
            await session.refresh(profile)
            return self._to_record(user, profile)

    async def erase_account(
        self,
        *,
        tenant_id: UUID,
        user_id: UUID,
        storage_service: Any = None,
    ) -> datetime | None:
        """Anonymize user PII, purge unreferenced media, and revoke credentials cleanly."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            stmt = (
                select(User, ResidentProfile)
                .outerjoin(ResidentProfile, ResidentProfile.user_id == User.id)
                .where(User.tenant_id == tenant_id, User.id == user_id)
            )
            row = (await session.execute(stmt)).first()
            if row is None or row[0].status == "deleted":
                return None
            user, profile = row[0], row[1]
            old_username = user.username
            user.username = f"deleted-{user.id.hex[:12]}"
            user.phone = None
            user.pin_hash = "REVOKED"
            user.status = "deleted"
            user.failed_pin_attempts = 0
            user.locked_until = None
            if profile is not None:
                profile.display_name = "Deleted User"
                profile.ward = None

            erased_media_count = await self._purge_unreferenced_user_media(
                session,
                tenant_id=tenant_id,
                user_id=user.id,
                storage_service=storage_service,
            )
            session.add(
                AuditLog(
                    tenant_id=tenant_id,
                    actor_id=user.id,
                    action="dpdp_account_erased",
                    entity_type="user",
                    entity_id=user.id,
                    before_json={"username": old_username, "status": "active"},
                    after_json={
                        "username": user.username,
                        "status": "deleted",
                        "erased_media_count": erased_media_count,
                    },
                )
            )
            await session.commit()
            return now

    @staticmethod
    async def _purge_unreferenced_user_media(
        session: AsyncSession,
        *,
        tenant_id: UUID,
        user_id: UUID,
        storage_service: Any,
    ) -> int:
        owned_assets = (
            await session.scalars(
                select(MediaAsset).where(
                    MediaAsset.tenant_id == tenant_id,
                    MediaAsset.owner_id == user_id,
                )
            )
        ).all()
        if not owned_assets:
            return 0
        referenced_ids: set[str] = set()
        grievance_refs = (
            await session.execute(
                select(Grievance.audio_asset_id, Grievance.media_asset_ids).where(
                    Grievance.tenant_id == tenant_id
                )
            )
        ).all()
        for audio_uid, media_list in grievance_refs:
            if audio_uid is not None:
                referenced_ids.add(str(audio_uid))
            for raw_id in media_list or ():
                referenced_ids.add(str(raw_id))
        notice_refs = (
            await session.scalars(
                select(Notice.audio_asset_id).where(
                    Notice.tenant_id == tenant_id, Notice.audio_asset_id.is_not(None)
                )
            )
        ).all()
        referenced_ids.update(str(uid) for uid in notice_refs if uid is not None)
        report_assets = (
            await session.scalars(
                select(InspectionReport.evidence_asset_ids).where(
                    InspectionReport.tenant_id == tenant_id
                )
            )
        ).all()
        for asset_list in report_assets:
            for raw_id in asset_list:
                referenced_ids.add(str(raw_id))

        erased = 0
        for asset in owned_assets:
            if str(asset.id) in referenced_ids:
                continue
            if storage_service is not None:
                await storage_service.delete_object(object_key=asset.object_key)
            await session.delete(asset)
            erased += 1
        return erased

    async def withdraw_consent(
        self,
        *,
        tenant_id: UUID,
        actor_id: UUID,
        is_admin: bool,
        consent_id: UUID,
        reason: str | None,
    ) -> tuple[UUID, str, datetime] | None:
        """Record a DPDP consent withdrawal event for a tenant-scoped consent record."""
        now = datetime.now(UTC)
        async with self._session_factory() as session:
            consent = await session.scalar(
                select(ConsentLog).where(
                    ConsentLog.id == consent_id,
                    ConsentLog.tenant_id == tenant_id,
                )
            )
            if consent is None:
                return None
            is_owner = actor_id in {consent.user_id, consent.beneficiary_id, consent.operator_id}
            if not (is_owner or is_admin):
                raise ProblemDetailError(
                    status_code=status.HTTP_403_FORBIDDEN,
                    title="Forbidden",
                    detail="You are not authorized to withdraw this consent record.",
                    error_type="https://gramsetu.local/problems/forbidden-role",
                )
            withdrawal = ConsentLog(
                tenant_id=tenant_id,
                user_id=consent.user_id,
                beneficiary_id=consent.beneficiary_id,
                purpose=f"withdraw:{consent.purpose}"[:120],
                mode="withdrawn",
                operator_id=actor_id,
                created_at=now,
            )
            session.add(withdrawal)
            await session.flush()
            session.add(
                AuditLog(
                    tenant_id=tenant_id,
                    actor_id=actor_id,
                    action="dpdp_consent_withdrawn",
                    entity_type="consent_log",
                    entity_id=consent.id,
                    before_json={"purpose": consent.purpose, "mode": consent.mode},
                    after_json={
                        "withdrawal_log_id": str(withdrawal.id),
                        "mode": "withdrawn",
                        "reason": reason.strip() if reason else None,
                    },
                )
            )
            await session.commit()
            return withdrawal.id, consent.purpose, now
