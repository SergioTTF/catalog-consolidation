package com.marketplace.catalog.application.evaluation;

public enum MatchEvaluationStage {
    OVERALL,
    EXACT_MATCH,
    HEURISTIC_MATCH,
    LLM_ASSISTED_MATCH,
    HUMAN_REVIEWED_DECISION
}
