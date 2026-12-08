# Coding style
- Follow `docs/dev/CODING_STANDARDS.md`.
- Kotlin: MVVM + Clean Architecture; repositories over Room; no business logic in Composables; ktlint + detekt clean; no `!!`.
- Python: typed, `ruff` + `mypy` clean; Pydantic models at every boundary; async SQLAlchemy; no blocking calls in async paths.
- TypeScript: strict mode; no `any` without a comment; ESLint clean.
- Small functions, explicit names, no dead code, no commented-out code, no TODO without a task ID.
- Comments explain why, not what. Every public API has a docstring/KDoc.
