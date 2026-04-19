package com.marketplace.catalog.application.evaluation;

import java.util.List;

public record MatchEvaluationReport(
        MatchEvaluationSummary overall,
        List<MatchEvaluationSummary> stageSummaries,
        List<MatchEvaluationResult> caseResults
) {

    public MatchEvaluationReport {
        stageSummaries = List.copyOf(stageSummaries);
        caseResults = List.copyOf(caseResults);
    }
}
