---
description: Update branch with latest main safely
---
1. Ensure the working tree is clean (`git status`); commit or stash first.
2. `git fetch origin && git merge origin/main` (prefer merge over rebase for shared branches).
3. Resolve conflicts carefully; never discard others' changes. Re-run lint + tests.
4. Delete merged local branches with `git branch -d` only (never `-D` without approval).
