# Reusable Prompts

## Kickoff prompt for Antigravity (paste once at the start of a session)
```
You are working in the GramSetu repository. Read AGENTS.md first and follow it strictly, then read docs/agent/PROJECT_STATE.md, docs/agent/TASKS.md, docs/agent/HANDOFF.md and docs/dev/LESSONS.md.
Do not write code yet. Step 1: audit the docs for contradictions, gaps and unclear items versus docs/product/source/Smart_Village_Minor_Project_Synopsis.pdf and report them. Step 2: propose answers or options for each item in docs/agent/DECISIONS_PENDING.md without deciding on my behalf. Step 3: wait for my approval.
Rules: work on one task ID at a time, on a feature branch, never commit to main, never add dependencies or change schema/auth/sync/CI without an approved ADR, stay within docs/product/SCOPE.md, and end with the handoff workflow.
```

## Task prompt
```
Start task T-___ using the start-task workflow. Produce a plan (files, tests, docs, risks) and wait for approval if it touches schema/auth/sync/CI/dependencies. Then implement with tests, run the finalize-task workflow, and write the handoff.
```

## Review prompt (for a second AI)
```
Review the diff on branch <name> using docs/audit/CODE_REVIEW_CHECKLIST.md. List problems by severity; do not rewrite code unless asked.
```

## Doc drift check
```
Run the audit workflow, section "Docs drift", and list mismatches between code and API_SPEC/DATA_MODEL/SYNC_PROTOCOL.
```
