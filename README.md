# Catalog Consolidation

Java solution for a marketplace catalog consolidation take-home assignment.

## Problem Summary

The existing store already has a canonical `Product` catalog in SQLite. Incoming marketplace files contain seller-specific product entries. The application must:

- insert truly new products into the catalog
- avoid duplicating existing products
- link every incoming seller product to the canonical catalog product
- stay safe to run multiple times against the same input

## Inputs

- SQLite database: `catalog.db`
- Sample marketplace input: `ProductEntry.json`

## Tech Stack

- Java 17
- Maven
- SQLite via JDBC
- Jackson for JSON parsing
- JUnit 5 for tests

## Architecture

The code keeps a small, explicit structure that is easy to discuss in an interview:

- `cli`
  Parses import and review commands and prints human-readable summaries.
- `application`
  Orchestrates the import use case, transaction handling, validation, and reporting.
- `domain`
  Encapsulates normalization and duplicate matching rules.
- `persistence`
  Owns JDBC access and the inline SQLite schema migration.
- `runtime`
  Wires the optional HTTP-backed adjudicator used only when the LLM lane is enabled and configured.
- `model`
  Holds the simple record types shared across layers.

High-level flow:

1. Parse the incoming JSON file into `IncomingProduct` records.
2. Open the SQLite connection and start a transaction.
3. Run the schema migration for `SellerProduct`.
4. Load existing catalog products and build an in-memory normalized index.
5. Validate each incoming row.
6. Match by a normalized exact key, defaulting to `name + brand + category`.
7. Insert a new canonical product only when no match exists.
8. Insert the seller link unless it already exists for the same seller and external id.
9. Commit on success or roll back on failure.

## Matching Rule

The default exact-match rule is normalized matching on:

- `name`
- `brand`
- `category`

You can narrow the exact-match key during import with `--match-fields`, using any non-empty subset of `name`, `brand`, and `category`. For example, `--match-fields name,brand` keeps the fast-path exact key on those two fields only. Heuristic scoring, review routing, and optional LLM adjudication remain unchanged after an exact-key miss.

Normalization handles:

- case differences
- repeated spaces
- punctuation and quote variations
- accent removal
- blank `brand` or `category` values as empty strings

This rule was chosen because it matches the sample data well while staying deterministic and easy to defend.

## Assumptions And Tradeoffs

- `sellerName`, external seller product id, and product `name` are required for safe importing.
- Malformed rows are skipped with reporting instead of failing the entire import.
- Re-importing the same seller file should be idempotent.
- If the existing catalog already contains duplicate canonical products for the same normalized key, the importer links to the first one loaded rather than trying to merge historical catalog data during import.
- The schema migration stays inline in code because this is a single-purpose take-home, and the migration is small enough to keep close to the import logic.
- Duplicate seller links are prevented with a unique index on `(SellerName, ExternalSellerProductId)`.
- Legacy `SellerProduct` rows are preserved during migration by rebuilding the table and mapping the old integer `SellerProductId` into the new text external id column.

## Matching Strategy

The matcher now keeps the exact normalized key as the fastest path, then falls back to conservative heuristic scoring, then optional LLM adjudication for borderline cases, and finally human review for anything still ambiguous.

That layering keeps the system explainable while still improving recall for cases like reordered words, missing words, and common aliases. The main tradeoff is that every extra step raises the risk of false positives, so the heuristics stay intentionally conservative and review-required rows remain durable instead of being auto-merged.

The review lane now stores the human outcome as `MATCH_ACCEPTED` or `MATCH_REJECTED`, which gives us a clean signal for future threshold tuning without changing the core import flow.

## Workflow Overview

The v2 flow is easier to understand if we separate it into four high-level workflows: the import pipeline, the matching pipeline, the human review lane, and the evaluation loop. The diagrams below are intentionally high level so they explain the system behavior without mirroring every branch in the code.

### Import Workflow

This is the top-level lifecycle of an import run. Valid rows either match an existing product, create a new canonical product, or get routed into the review lane when the system cannot make a safe automatic decision.

```mermaid
flowchart TD
    A["Start import"] --> B["Read input file"]
    B --> C["Run schema migration"]
    C --> D["Load catalog and indexes"]
    D --> E["Process each incoming product"]

    E --> F{"Valid row?"}
    F -- No --> G["Skip and record note"]
    F -- Yes --> H["Run matching pipeline"]

    H --> I{"Decision"}
    I -- "Auto match" --> J["Link seller product"]
    I -- "Create new" --> K["Insert canonical product and link seller product"]
    I -- "Review required" --> L["Queue review case"]

    G --> M["Continue import"]
    J --> M
    K --> M
    L --> M

    M --> N["Commit transaction"]
    N --> O["Print summary report"]
```

### Matching Strategy Flow

The matcher moves from the safest and most deterministic path to the more flexible fallback stages. Exact matching stays first, heuristics improve recall for naming variations, and the optional LLM step only helps with borderline cases that are already narrowed down when a runtime adjudicator endpoint is configured.

```mermaid
flowchart TD
    A["Incoming product"] --> B["Exact normalized match"]
    B --> C{"Found?"}

    C -- Yes --> D["Auto match"]
    C -- No --> E["Heuristic candidate search"]
    E --> F["Score best candidates"]
    F --> G{"Confident enough?"}

    G -- Yes --> D
    G -- No --> H{"LLM enabled for borderline case?"}

    H -- Yes --> I["LLM advisory step"]
    H -- No --> J["Send to human review"]

    I --> K{"Confident outcome?"}
    K -- Yes --> L["Use advisory result"]
    K -- No --> J

    L --> M["Final decision"]
    D --> M
    J --> M
```

### Human Review Workflow

When an item is too ambiguous to merge automatically, the system persists the case instead of making a risky guess. Reviewer decisions are stored so the same seller product can be reprocessed safely without duplicating products or links.

```mermaid
flowchart TD
    A["Ambiguous match"] --> B["Store review case"]
    B --> C["Wait for reviewer action"]

    C --> D{"Reviewer decision"}
    D -- "Match existing product" --> E["Approve match"]
    D -- "Create new canonical product" --> F["Approve new product"]

    E --> G["Persist resolved product"]
    F --> G

    G --> H["Apply decision on next processing"]
    H --> I["Keep reprocessing idempotent"]
```

### Feedback And Tuning Loop

The review lane is not only an operational safeguard. It also creates labeled outcomes that help tune thresholds over time. Combined with benchmark fixtures, that gives the project a lightweight feedback loop for improving recall without losing precision.

```mermaid
flowchart TD
    A["Import results"] --> B["Collect review outcomes"]
    C["Benchmark fixtures"] --> D["Run evaluation"]

    B --> E["Measure accepted and rejected matches"]
    D --> F["Measure quality by stage"]

    E --> G["Tune thresholds and safeguards"]
    F --> G
    G --> H["Improve future matching decisions"]
```

## Schema Notes

The provided starter schema has a mismatch:

- incoming seller product ids are string GUIDs
- the legacy `SellerProduct.SellerProductId` shape is integer-based

The implemented migration:

- creates `SellerProduct` with `ExternalSellerProductId TEXT NOT NULL` for fresh databases
- rebuilds legacy `SellerProduct` tables when needed
- preserves legacy rows during rebuild
- enforces uniqueness for repeated imports from the same seller

## Project Layout

```text
src/main/java/com/marketplace/catalog
  CatalogConsolidationApplication.java
  application/
  cli/
  domain/
  model/
  persistence/
  runtime/

src/test/java/com/marketplace/catalog
  application/
  cli/
  domain/
  persistence/
  runtime/
```

## Running The Project

Java 17 and Maven must be installed and available on `PATH`.

Verify the environment first:

```powershell
java -version
mvn -version
```

Run the test suite:

```powershell
mvn test
```

Run the importer against a copied database to preserve the original fixture:

```powershell
Copy-Item catalog.db catalog.local.db -Force
mvn exec:java -Dexec.args="--db catalog.local.db --input ProductEntry.json"
```

Run the importer with a custom exact-match key:

```powershell
Copy-Item catalog.db catalog.local.db -Force
mvn exec:java -Dexec.args="--db catalog.local.db --input ProductEntry.json --match-fields name,brand"
```

List pending manual-review rows:

```powershell
mvn exec:java -Dexec.args="review list --db catalog.local.db"
```

Approve a queued row by linking it to an existing canonical product:

```powershell
mvn exec:java -Dexec.args="review approve-match --db catalog.local.db --seller MegaStore --external-id seller-2-product-1 --product-id 2"
```

Approve a queued row by creating a new canonical product:

```powershell
mvn exec:java -Dexec.args="review approve-new-product --db catalog.local.db --seller MegaStore --external-id seller-2-product-1"
```

Optional LLM adjudication uses a plain HTTP JSON endpoint and stays off by default. The runtime only attempts the LLM step when both `catalog.matcher.llm-enabled=true` and an endpoint are configured.

Supported configuration:

- System property `catalog.matcher.llm-enabled` or env var `CATALOG_MATCHER_LLM_ENABLED`
- System property `catalog.matcher.llm-endpoint` or env var `CATALOG_MATCHER_LLM_ENDPOINT`
- Optional system property `catalog.matcher.llm-api-key` or env var `CATALOG_MATCHER_LLM_API_KEY`
- Optional system property `catalog.matcher.llm-timeout-ms` or env var `CATALOG_MATCHER_LLM_TIMEOUT_MS`

The endpoint receives the serialized `MatchAdjudicationRequest` record and should respond with the `MatchAdjudication` shape already used inside the domain. In practice that means a JSON response like:

```json
{
  "outcome": "MATCH_EXISTING",
  "matchedProductId": 42,
  "confidence": 0.91,
  "rationale": "Same product family with the same key model identifiers.",
  "reasons": ["LLM_ADJUDICATION_MATCH"]
}
```

Example PowerShell session with the optional advisory step enabled:

```powershell
$env:CATALOG_MATCHER_LLM_ENABLED = "true"
$env:CATALOG_MATCHER_LLM_ENDPOINT = "http://localhost:8080/adjudications"
Copy-Item catalog.db catalog.local.db -Force
mvn exec:java -Dexec.args="--db catalog.local.db --input ProductEntry.json"
```

## Example Summary Output

Example of a successful run with one malformed row:

```text
Import status: SUCCESS
Summary:
Processed rows: 3
Inserted products: 1
Matched products: 1
Queued review rows: 0
Skipped rows: 1
Created seller links: 2
Pending manual review rows: 0
Notes:
 - Row 2 skipped: seller name is required, product name is required
```

Example of importing the same file twice:

```text
Import status: SUCCESS
Summary:
Processed rows: 3
Inserted products: 0
Matched products: 3
Queued review rows: 0
Skipped rows: 3
Created seller links: 0
Pending manual review rows: 0
Notes:
 - Skipped 3 duplicate seller link(s).
```

## Test Coverage

The test suite covers the main decision points:

- normalization rules
- matching behavior, including intentional non-fuzzy cases
- end-to-end import against a temporary SQLite database
- repeated-import idempotency
- schema migration behavior, including the provided starter database
- benchmark cases for reordered words, missing words, aliases, and false-positive traps
- stage-level evaluation summaries for exact, heuristic, LLM-assisted, and human-reviewed decisions

The benchmark fixture lives at `src/test/resources/com/marketplace/catalog/evaluation/match-benchmarks.json`, and the evaluator in `src/main/java/com/marketplace/catalog/application/evaluation` produces precision/recall-style summaries from it.

## Evaluation And Rollout

The safest rollout path is:

1. Keep exact matching as the default fast path.
2. Use the benchmark suite to tune heuristic thresholds before widening auto-match coverage.
3. Enable the optional HTTP-backed LLM adjudication only for borderline cases and only when the heuristic score is already close to the review band.
4. Review accepted versus rejected outcomes from `ProductMatchReview` before lowering thresholds again.

Operational safeguards:

- `REVIEW_REQUIRED` rows are persisted and deduplicated by seller and external product id.
- The importer stays transactional, so a failed import or review update rolls back cleanly.
- Unique indexes protect repeated imports from creating duplicate seller links or duplicate review rows.
- The review outcome label is stored explicitly so future threshold tuning can use labeled accept/reject data instead of guessing from the final catalog state.
- The benchmark fixtures include false-positive traps so we can watch precision as recall improves.

## Review Notes

Final review was focused on edge cases and transaction behavior:

- Migration and import now run inside the same outer transaction, so a failed import does not leave the database partially updated after the connection is opened.
- Row-level validation protects required fields before matching or inserting.
- Duplicate seller links are skipped safely instead of turning a repeated import into a hard failure.
- Heuristic matching is intentionally conservative, and LLM assistance stays optional behind matcher settings plus an explicit runtime endpoint.

## Next Steps

The task breakdown lives in `TASKS_V2.md`.
