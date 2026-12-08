"""Async SQLAlchemy repository implementations backed by PostgreSQL."""

from datetime import datetime
from uuid import UUID

from sqlalchemy import select, update
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.models.core import GramPanchayat, ResidentProfile, User
from app.repositories.auth_repo import TenantRecord, UserRecord


class SqlAlchemyTenantRepository:
    """PostgreSQL-backed repository for Gram Panchayat tenants."""

    def __init__(self, session_factory: async_sessionmaker[AsyncSession]) -> None:
        self._session_factory = session_factory

    @staticmethod
    def _to_record(row: GramPanchayat) -> TenantRecord:
        return TenantRecord(
            id=row.id,
            name=row.name,
            district=row.district,
            state=row.state,
            languages=list(row.languages),
            is_active=row.is_active,
            created_at=row.created_at,
        )

    async def list_active(self) -> list[TenantRecord]:
        async with self._session_factory() as session:
            stmt = (
                select(GramPanchayat)
                .where(GramPanchayat.is_active.is_(True))
                .order_by(GramPanchayat.name.asc())
            )
            rows = (await session.scalars(stmt)).all()
            return [self._to_record(row) for row in rows]

    async def get_by_id(self, tenant_id: UUID) -> TenantRecord | None:
        async with self._session_factory() as session:
            stmt = select(GramPanchayat).where(
                GramPanchayat.id == tenant_id,
                GramPanchayat.is_active.is_(True),
            )
            row = await session.scalar(stmt)
            return self._to_record(row) if row is not None else None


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
