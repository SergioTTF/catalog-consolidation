# Skill: Safe Import

Use this skill when a task involves importer runs, sample data, or any workflow that touches the SQLite database.

## Golden Path

1. Read `README.md` for the current architecture and importer behavior.
2. Create a local copy of the fixture database:
   `Copy-Item catalog.db catalog.local.db -Force`
3. Run importer commands against `catalog.local.db`, never `catalog.db`.
4. If the task changes matching, persistence, or schema behavior, do an extra sanity check that repeated imports still behave safely.

## Protected Artifact

- `catalog.db` is a fixture database and should be treated as read-only.

## Related Safeguard

The repo hook at `scripts/hooks/pre-commit.ps1` is meant to block accidental commits of:

- `catalog.db`
- `target/`
- local database copies such as `catalog.local.db`
- `.claude/settings.local.json`
