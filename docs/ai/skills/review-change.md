# Skill: Review Change

Use this skill when reviewing a change or doing a final self-check before handoff.

## Review Focus

- `domain/`: duplicate matching precision, false positives, and explanation of matching behavior
- `persistence/`: schema changes, migration safety, duplicate handling, and repository correctness
- `application/`: transaction boundaries, reporting, and import orchestration behavior
- `pom.xml`: dependency changes that alter runtime or verification behavior

## Review Questions

- Could this change break repeated-import idempotency?
- Could this change accidentally mutate or rely on `catalog.db` directly?
- Does the change widen matching behavior in a way that could increase false positives?
- Does transaction or migration behavior still fail safely?
- Are the docs or workflow notes now out of sync with the real commands or behavior?

## Output Style

- Lead with concrete risks, regressions, or missing verification.
- Call out testing gaps explicitly.
- If no issues are found, say that clearly and mention any residual uncertainty.
