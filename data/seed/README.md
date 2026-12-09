# Synthetic Development Seed Data (`data/seed/`)

**STRICTLY SYNTHETIC DATA — NEVER REAL CITIZEN PII.**  
All accounts, names, phone numbers (`+91-90000-000XX` placeholder range), coordinates, notices, works, and complaints in this folder are fictional fixtures for local development, cross-tenant testing, and demos (`D-003`, `PRIVACY_AND_DATA.md`).

## Seeded Tenants (`D-003`)
| Tenant | UUID | District / State | Languages |
|---|---|---|---|
| Rampur GP | `0193a8f0-0000-7000-8000-000000000001` | Sitapur, Uttar Pradesh | `["hi", "en"]` |
| Kishanpur GP | `0193a8f0-0000-7000-8000-000000000002` | Sitapur, Uttar Pradesh | `["hi", "en"]` |

## Demo Accounts (`DEV ONLY`)
| Tenant | Username | PIN | Role | Language |
|---|---|---|---|---|
| Rampur GP | `sita_devi` | `1234` | `resident` | `hi` |
| Rampur GP | `mohan_sahayak` | `2345` | `sahayak` | `hi` |
| Rampur GP | `sunita_field` | `3456` | `field_worker` | `hi` |
| Rampur GP | `pradhan_rampur` | `4567` | `official` | `hi` |
| Rampur GP | `verifier_water` | `5678` | `verifier` | `en` |
| Rampur GP | `admin_rampur` | `6789` | `admin` | `en` |
| Kishanpur GP | `rekha_beta` | `1234` | `resident` | `hi` |
| Kishanpur GP | `admin_kishanpur` | `6789` | `admin` | `hi` |

## Usage
```bash
cd backend
uv run alembic upgrade head
uv run python -m scripts.seed_dev
```
Running `python -m scripts.seed_dev` multiple times is idempotent and creates zero duplicate records.
