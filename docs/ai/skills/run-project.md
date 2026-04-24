# Skill: Run Project

Use this skill when the task is to run the project, verify the environment, or execute the importer locally.

## Commands

- Verify Java: `java -version`
- Verify Maven: `mvn -version`
- Run the tests: `mvn test`
- Create a safe local database copy:
  `Copy-Item catalog.db catalog.local.db -Force`
- Run the importer against the local copy:
  `mvn exec:java -Dexec.args="--db catalog.local.db --input ProductEntry.json"`
- Run the importer with a custom exact-match key:
  `mvn exec:java -Dexec.args="--db catalog.local.db --input ProductEntry.json --match-fields name,brand"`
- List pending review rows:
  `mvn exec:java -Dexec.args="review list --db catalog.local.db"`
- Approve a pending row against an existing product:
  `mvn exec:java -Dexec.args="review approve-match --db catalog.local.db --seller MegaStore --external-id seller-2-product-1 --product-id 2"`
- Approve a pending row by creating a new product:
  `mvn exec:java -Dexec.args="review approve-new-product --db catalog.local.db --seller MegaStore --external-id seller-2-product-1"`

## Rules

- Never point importer runs at `catalog.db`.
- Prefer reviewer commands against `catalog.local.db` as well.
- Prefer the commands above over ad hoc variants unless the task requires something else.
- If Java or Maven is missing in the current environment, say that clearly instead of implying the run succeeded.
