# Skill: Test Change

Use this skill when a change might affect runtime behavior, import safety, or build behavior.

## When Tests Are Required

- Any change under `src/main/java`
- Any change to `pom.xml`

Run:

```powershell
mvn test
```

## Extra Checks For Risky Changes

If the change touches matching, persistence, or schema behavior:

- confirm the fixture database was not modified in place
- confirm the intended workflow still uses `catalog.local.db`
- confirm repeated imports are still expected to behave safely and idempotently

## Reporting

- If tests were run, say so in the final handoff.
- If tests could not be run because Java or Maven is unavailable, say that explicitly.
