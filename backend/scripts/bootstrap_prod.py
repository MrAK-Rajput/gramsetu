"""Idempotent production Gram Panchayat & initial staff bootstrap CLI."""

from __future__ import annotations

import asyncio
import json
import os
from uuid import uuid4

from geoalchemy2.elements import WKTElement
from sqlalchemy import select

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.core.config import get_settings
from app.core.db import DatabaseManager
from app.models.core import Department, GramPanchayat, ResidentProfile, User

_DEFAULT_DEPARTMENTS = (
    ("Drinking Water & Sanitation", 72),
    ("Roads & Drainage", 120),
    ("Streetlights & Electricity", 48),
    ("Health & Nutrition", 72),
    ("Primary Education", 120),
    ("Welfare & Certificates", 168),
    ("Panchayat Administration", 120),
)


async def bootstrap_tenant() -> dict[str, object]:
    """Create initial Gram Panchayat, departments, and staff users if absent."""
    settings = get_settings()
    gp_name = os.getenv("PILOT_GP_NAME", "Rampur Gram Panchayat").strip()
    district = os.getenv("PILOT_GP_DISTRICT", "Sitapur").strip()
    state = os.getenv("PILOT_GP_STATE", "Uttar Pradesh").strip()
    languages = [
        lang.strip()
        for lang in os.getenv("PILOT_GP_LANGUAGES", "hi,en").split(",")
        if lang.strip()
    ] or ["hi", "en"]
    lat = float(os.getenv("PILOT_GP_LATITUDE", "27.5680"))
    lon = float(os.getenv("PILOT_GP_LONGITUDE", "80.6790"))
    delta = 0.015
    polygon_wkt = (
        f"MULTIPOLYGON((({lon - delta} {lat - delta}, {lon + delta} {lat - delta}, "
        f"{lon + delta} {lat + delta}, {lon - delta} {lat + delta}, {lon - delta} {lat - delta})))"
    )

    staff_specs = (
        (
            Role.ADMIN,
            os.getenv("PILOT_ADMIN_USERNAME", "gp_admin").strip().lower(),
            os.getenv("PILOT_ADMIN_INITIAL_PIN", "482910").strip(),
            "GP Administrator",
        ),
        (
            Role.VERIFIER,
            os.getenv("PILOT_VERIFIER_USERNAME", "gp_verifier").strip().lower(),
            os.getenv("PILOT_VERIFIER_INITIAL_PIN", "591024").strip(),
            "Scheme Verifier",
        ),
        (
            Role.OFFICIAL,
            os.getenv("PILOT_OFFICIAL_USERNAME", "gp_official").strip().lower(),
            os.getenv("PILOT_OFFICIAL_INITIAL_PIN", "374820").strip(),
            "Panchayat Secretary",
        ),
        (
            Role.FIELD_WORKER,
            os.getenv("PILOT_FIELD_WORKER_USERNAME", "gp_field").strip().lower(),
            os.getenv("PILOT_FIELD_WORKER_INITIAL_PIN", "648291").strip(),
            "Field Worker",
        ),
    )

    db = DatabaseManager(settings.database_url)
    created_users = 0
    created_depts = 0
    created_tenant = False
    try:
        async with db.session_factory() as session:
            tenant = await session.scalar(
                select(GramPanchayat).where(
                    GramPanchayat.name == gp_name,
                    GramPanchayat.district == district,
                    GramPanchayat.state == state,
                )
            )
            if tenant is None:
                tenant = GramPanchayat(
                    id=uuid4(),
                    name=gp_name,
                    district=district,
                    state=state,
                    languages=languages,
                    geo_boundary=WKTElement(polygon_wkt, srid=4326),
                    is_active=True,
                )
                session.add(tenant)
                await session.flush()
                created_tenant = True

            for dept_name, sla_hours in _DEFAULT_DEPARTMENTS:
                existing_dept = await session.scalar(
                    select(Department).where(
                        Department.tenant_id == tenant.id,
                        Department.name == dept_name,
                    )
                )
                if existing_dept is None:
                    session.add(
                        Department(
                            id=uuid4(),
                            tenant_id=tenant.id,
                            name=dept_name,
                            sla_hours=sla_hours,
                        )
                    )
                    created_depts += 1

            for role, username, pin, display_name in staff_specs:
                existing_user = await session.scalar(
                    select(User).where(User.tenant_id == tenant.id, User.username == username)
                )
                if existing_user is None:
                    user = User(
                        id=uuid4(),
                        tenant_id=tenant.id,
                        username=username,
                        pin_hash=hash_pin(pin),
                        role=role.value,
                        status="active",
                    )
                    session.add(user)
                    await session.flush()
                    session.add(
                        ResidentProfile(
                            user_id=user.id,
                            display_name=display_name,
                            language=languages[0],
                            ward="HQ",
                        )
                    )
                    created_users += 1

            await session.commit()
            return {
                "tenant_id": str(tenant.id),
                "name": tenant.name,
                "created_tenant": created_tenant,
                "created_departments": created_depts,
                "created_users": created_users,
            }
    finally:
        await db.dispose()


if __name__ == "__main__":
    print(json.dumps(asyncio.run(bootstrap_tenant())))
