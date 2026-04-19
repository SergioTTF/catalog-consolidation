# Implementation Tasks

## Phase 1: Foundation

- Confirm the final duplicate-matching rule: exact match only or normalized `name + brand + category`
- Decide the package naming and coding conventions for the submission
- Install Java 17 and Maven locally so the project can be compiled and tested

## Phase 2: Schema Migration

- Inspect `SellerProduct` and decide how to preserve or replace the current `SellerProductId INTEGER NOT NULL`
- Add support for a text external seller product id
- Add uniqueness protection for repeated imports from the same seller
- Decide whether to keep the migration inline in code or in a dedicated SQL migration file

## Phase 3: Core Import Flow

- Parse the JSON input file into `IncomingProduct` objects
- Load current catalog products from SQLite
- Normalize incoming and catalog values
- Match incoming products against existing catalog products
- Insert new products when no match exists
- Insert seller links for both new and duplicate products
- Wrap the import in a transaction

## Phase 4: Safety And Idempotency

- Prevent duplicate seller links when the same file is imported twice
- Validate required fields such as seller name and product name
- Decide how to handle malformed rows: fail fast or skip with reporting
- Add import summary output with counts for processed, inserted, matched, and skipped

## Phase 5: Tests

- Unit test normalization rules
- Unit test matching behavior
- Integration test import against a temporary SQLite database
- Test repeated imports for idempotency
- Test schema migration behavior from the provided starter database

## Phase 6: Interview Polish

- Document assumptions and tradeoffs in the README
- Add a short architecture section and explain why fuzzy matching was deferred
- Add example command lines and expected summary output
- Run a final code review focused on edge cases and transaction behavior

