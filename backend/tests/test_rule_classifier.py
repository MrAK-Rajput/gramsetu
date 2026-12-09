"""Unit evaluation (>=90% accuracy) & Postgres integration tests for rule-based classifier."""

from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import Department, ResidentProfile, User
from app.services.classifier_service import classify_grievance_text
from tests.conftest import GP_ALPHA_ID

EVALUATION_CASES: list[tuple[str, str]] = [
    ("Ward 2 handpump is not pumping water since three days", "water"),
    ("Tap water in primary school has foul smell and dirt", "water"),
    ("Main drinking water pipeline leak near banyan tree", "water"),
    ("Borewell motor burned out, residents have no water supply", "water"),
    ("वार्ड 4 का हैंडपंप तीन दिन से खराब है, पीने का पानी नहीं आ रहा", "water"),
    ("गांव की पानी टंकी में गंदा पानी आ रहा है, नल से बदबू है", "water"),
    ("पेयजल पाइपलाइन फूट गई है जिससे सारा पानी बह रहा है", "water"),
    ("Open drain is clogged and overflowing onto the lane", "sanitation"),
    ("Garbage is not collected near market square since a week", "sanitation"),
    ("Community toilet lock broken and sewer overflowing", "sanitation"),
    ("प्राथमिक विद्यालय के पास नाली जाम है और गंदगी फैली है", "sanitation"),
    ("मोहल्ले में कचरा और कूड़ा नहीं उठ रहा, बदबू बहुत है", "sanitation"),
    ("शौचालय की सफाई कई दिनों से नहीं हुई है", "sanitation"),
    ("Large potholes on main approach road causing accidents", "roads"),
    ("Culvert collapsed after rain and street is muddy", "roads"),
    ("Broken road near temple causes severe waterlogging", "roads"),
    ("मुख्य सड़क पर बड़े गड्ढे हो गए हैं, पुलिया भी टूट गई है", "roads"),
    ("खड़ंजा रास्ता खराब होने से जलभराव हो गया है", "roads"),
    ("Village transformer sparked and failed last evening", "electricity"),
    ("Three streetlights near bus stop are not working at night", "electricity"),
    ("Hanging live electric wire near field boundary wall", "electricity"),
    ("बिजली का ट्रांसफार्मर जल गया है, रात में अंधेरा रहता है", "electricity"),
    ("गली की स्ट्रीट लाइट बंद है और बिजली का तार टूटा है", "electricity"),
    ("Primary clinic dispensary out of fever medicine", "health"),
    ("Need mosquito fogging near pond where dengue cases rose", "health"),
    ("Anganwadi centre immunization vaccine session delayed", "health"),
    ("अस्पताल में बुखार की दवाई नहीं मिल रही, स्वास्थ्य केंद्र बंद है", "health"),
    ("आंगनवाड़ी में टीकाकरण नहीं हुआ और मच्छर बढ़ रहे हैं", "health"),
    ("Ration card member addition pending for two months", "general"),
    ("Old age pension not credited for quarter", "general"),
    ("MGNREGA job card wage payment delayed", "general"),
    ("मनरेगा और राशन कार्ड का काम पंचायत कार्यालय में अटका है", "general"),
]


async def _seed_user_and_login(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    *,
    tenant_id: UUID,
    username: str,
    role: Role,
    pin: str = "4321",
) -> tuple[str, UUID]:
    user_id = uuid4()
    async with db_session_factory() as session:
        session.add(
            User(
                id=user_id,
                tenant_id=tenant_id,
                username=username,
                pin_hash=hash_pin(pin),
                role=role.value,
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=user_id,
                tenant_id=tenant_id,
                display_name=username.title(),
                language="hi",
            )
        )
        await session.commit()

    resp = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(tenant_id), "username": username, "pin": pin},
    )
    assert resp.status_code == 200
    return str(resp.json()["access_token"]), user_id


def test_bilingual_evaluation_accuracy_above_ninety_percent() -> None:
    """Rule classifier achieves >= 90% accuracy across 32 Hindi+English cases."""
    correct = 0
    for text, expected in EVALUATION_CASES:
        pred = classify_grievance_text(text)
        assert 0.0 < pred.confidence <= 1.0
        assert pred.department_name
        if pred.category == expected:
            correct += 1
    accuracy = correct / len(EVALUATION_CASES)
    assert accuracy >= 0.90, f"Expected >=0.90 accuracy, got {accuracy:.2%}"

    empty_pred = classify_grievance_text("unrecognized generic request")
    assert empty_pred.category == "general"
    assert empty_pred.confidence < 0.5


async def test_auto_category_submission_and_classify_endpoint_route_department(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify auto category & /grievances/classify resolve category + tenant Department.id."""
    res_token, _ = await _seed_user_and_login(
        client,
        db_session_factory,
        tenant_id=GP_ALPHA_ID,
        username="cls_resident",
        role=Role.RESIDENT,
    )
    guest_resp = await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    assert guest_resp.status_code == 200
    guest_token = guest_resp.json()["access_token"]

    water_dept_id = uuid4()
    works_dept_id = uuid4()
    async with db_session_factory() as session:
        session.add_all(
            [
                Department(
                    id=water_dept_id,
                    tenant_id=GP_ALPHA_ID,
                    name="Drinking Water & Sanitation",
                    contact="Jal Desk",
                ),
                Department(
                    id=works_dept_id,
                    tenant_id=GP_ALPHA_ID,
                    name="Public Works & Drainage",
                    contact="Works Desk",
                ),
            ]
        )
        await session.commit()

    preview_resp = await client.post(
        "/v1/grievances/classify",
        headers={"Authorization": f"Bearer {res_token}"},
        json={"description": "गली में स्ट्रीट लाइट बंद है और बिजली का तार टूटा है"},
    )
    assert preview_resp.status_code == 200
    preview = preview_resp.json()
    assert preview["category"] == "electricity"
    assert preview["department_id"] == str(works_dept_id)
    assert preview["department_name"] == "Public Works & Drainage"

    guest_classify = await client.post(
        "/v1/grievances/classify",
        headers={"Authorization": f"Bearer {guest_token}"},
        json={"description": "Handpump broken"},
    )
    assert guest_classify.status_code == 403

    client_id = str(uuid4())
    create_resp = await client.post(
        "/v1/grievances",
        headers={
            "Authorization": f"Bearer {res_token}",
            "Idempotency-Key": client_id,
        },
        json={
            "client_uuid": client_id,
            "channel": "voice",
            "category": "auto",
            "description": "वार्ड 1 का हैंडपंप खराब है, पीने का पानी बंद है",
        },
    )
    assert create_resp.status_code == 201
    created = create_resp.json()
    assert created["category"] == "water"
    assert created["department_id"] == str(water_dept_id)

    detail_resp = await client.get(
        f"/v1/grievances/{created['id']}",
        headers={"Authorization": f"Bearer {res_token}"},
    )
    assert detail_resp.status_code == 200
    assert detail_resp.json()["department_id"] == str(water_dept_id)
