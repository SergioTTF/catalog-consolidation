# AGENTS.md

Shared working agreement for AI coding agents in this repository.

## Project Map

- `README.md`: project overview, architecture, and current run commands
- `src/main/java/com/marketplace/catalog`: application, CLI, domain, model, and persistence code
- `src/test/java/com/marketplace/catalog`: test coverage for import, matching, CLI, and persistence behavior
- `docs/ai/safe-workflow.md`: lightweight overview of the AI-assisted workflow in this repo
- `docs/ai/skills/`: small task-specific playbooks for running, testing, reviewing, and safe import work
- `catalog.db`: fixture database, treat as read-only
- `ProductEntry.json`: sample marketplace input file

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

## Working Style

- Start with the README and the repo-local skills instead of guessing.
- Prefer small, reviewable changes.
- Treat idempotent import behavior as a core invariant of the project.

## Repo-Local Skills

- `docs/ai/skills/run-project.md`: exact commands for checking the environment, running tests, and executing the importer
- `docs/ai/skills/test-change.md`: when test execution is required and what extra checks are needed for risky changes
- `docs/ai/skills/review-change.md`: code review checklist for matcher, persistence, transaction, and schema risks
- `docs/ai/skills/safe-import.md`: safe workflow for local importer runs without mutating the fixture database
