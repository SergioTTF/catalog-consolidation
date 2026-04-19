# Safe Workflow For AI-Assisted Changes

This repository keeps AI collaboration intentionally small. The main contract lives in `AGENTS.md`, and the repeatable workflows live in `docs/ai/skills/`.

## Use These Skills

- `docs/ai/skills/run-project.md`
- `docs/ai/skills/test-change.md`
- `docs/ai/skills/review-change.md`
- `docs/ai/skills/safe-import.md`

## High-Risk Areas

- `domain/`: matching logic affects duplicate detection and false positives
- `persistence/`: repository and migration code can affect idempotency and schema safety
- `application/`: import orchestration can change transaction behavior and reporting
- `pom.xml`: dependency and build changes can alter the verification path

## Optional Local Git Hook

This repo includes `scripts/hooks/pre-commit.ps1` as a small safeguard for staged files. It is intentionally narrow and only blocks clearly unsafe or local-only artifacts such as:

- `catalog.db`
- `target/`
- local database copies like `catalog.local.db`
- `.claude/settings.local.json`

If you want to use it locally, wire your git pre-commit hook to run:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File scripts/hooks/pre-commit.ps1
```

If your environment uses PowerShell 7, `pwsh` works as well.

## Verification Notes

- For docs-only changes, the hook and a careful review are usually enough.
- For code changes under `src/main/java` or `pom.xml`, run `mvn test`.
- If the current environment does not have Java or Maven available, call that out clearly instead of implying verification happened.
