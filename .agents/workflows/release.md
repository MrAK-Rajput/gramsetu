---
description: Cut a release candidate
---
1. Confirm `main` CI is green and `docs/ops/RELEASE_CHECKLIST.md` is complete.
2. Update `CHANGELOG.md` (move Unreleased → version) and bump versions per `docs/git/VERSIONING.md`.
3. Tag `vX.Y.Z` (annotated). Build artifacts; verify APK size <30 MB and cold start <3 s on the reference device.
4. Record the release in `docs/ops/DEPLOYMENT.md` and `PROJECT_STATE.md`. Human approves publishing.
