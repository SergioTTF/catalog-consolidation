# CLAUDE.md

Project memory for Claude Code. Use `AGENTS.md` as the main shared contract for this repository, then use the sections below as the quick-start checklist.

## Approved Commands

- Verify the environment: `java -version` and `mvn -version`
- Run the tests: `mvn test`
- Create a safe local database copy before import work:
  `Copy-Item catalog.db catalog.local.db -Force`
- Run the importer against the safe local copy:
  `mvn exec:java -Dexec.args="--db catalog.local.db --input ProductEntry.json"`

## Safety Rules

- Do not edit `catalog.db` directly.
- Use a copied database such as `catalog.local.db` for local import runs.
- If `src/main/java` or `pom.xml` changes, run `mvn test` before finishing.
- Matcher, persistence, and schema changes are high-risk and need extra care.
- Do not commit `target/`, local database copies, IDE state, or local-only Claude settings.

## Definition Of Done

- Use the approved commands unless there is a clear reason to do otherwise.
- If matcher, persistence, or schema behavior changes, verify import safety and idempotency expectations before finishing.
- If commands cannot be run because required tools are missing in the current environment, say that explicitly in the final handoff.
- Keep instructions and workflow notes in sync when repo behavior changes.

## Repo-Local Skills

- `docs/ai/skills/run-project.md`
- `docs/ai/skills/test-change.md`
- `docs/ai/skills/review-change.md`
- `docs/ai/skills/safe-import.md`

Use these repo-local skills before improvising a workflow. `docs/ai/safe-workflow.md` stays as the short overview.
