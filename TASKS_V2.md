# V2 Upgrade Tasks

## Phase 1: Matching Pipeline Foundations

- Introduce a three-way match decision contract: `AUTO_MATCH`, `CREATE_NEW`, and `REVIEW_REQUIRED`
- Refactor the matcher so it returns a structured decision with confidence and reasons instead of exact-match-only `Optional`
- Preserve the current normalized exact match as the highest-confidence first stage
- Add importer/reporting support for review-queued rows without breaking repeated-import safety

## Phase 2: Review Lane Persistence

- Add a durable `ProductMatchReview` table instead of relying on temporary in-memory state
- Store incoming product payload, top candidate ids, confidence score, and machine-readable decision reasons
- Add uniqueness protection for repeated ambiguous imports from the same seller and external product id
- Extend the repository with methods to create, update, and resolve pending review cases

## Phase 3: Candidate Generation And Heuristics

- Build a candidate shortlist using blocking rules such as same brand, same category, overlapping high-signal tokens, or shared model-like identifiers
- Extract structured attributes from names such as model number, size, storage, pack count, and variant markers
- Add weighted heuristic scoring across lexical similarity and structured attribute agreement
- Define hard conflicts that should block auto-match, such as different model numbers or incompatible size/capacity values

## Phase 4: Human Review Workflow

- Prevent `REVIEW_REQUIRED` rows from creating canonical products or seller links until a reviewer decision exists
- Add a simple reviewer resolution flow for approve-match vs approve-new-product
- Persist reviewer outcome and apply it idempotently on reprocessing
- Expand import summaries and operational notes to surface pending manual-review workload

## Phase 5: LLM Adjudication

- Call an LLM only for borderline cases after candidate generation and heuristic scoring have narrowed the search space
- Limit LLM evaluation to the top few candidates and require structured JSON output with confidence and rationale
- Treat LLM output as advisory and keep deterministic guardrails for hard conflicts
- Add feature flags and thresholds so LLM-assisted matching can be enabled gradually

## Phase 6: Feedback Loop And Evaluation

- Record review outcomes so future threshold tuning can be based on accepted vs rejected matches
- Add benchmark fixtures with reordered words, missing words, aliases, and false-positive traps
- Track precision and recall for exact match, heuristic match, LLM-assisted match, and human-reviewed decisions
- Document tradeoffs, rollout strategy, and operational safeguards in the README

## First Task To Implement

- Implement the first vertical slice: add the three-way match decision contract, persist `REVIEW_REQUIRED` rows to a new review table, and update the importer/report to queue ambiguous rows instead of immediately inserting a new product
