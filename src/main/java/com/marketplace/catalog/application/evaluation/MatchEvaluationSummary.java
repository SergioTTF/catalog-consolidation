package com.marketplace.catalog.application.evaluation;

public record MatchEvaluationSummary(
        MatchEvaluationStage stage,
        int totalCases,
        int positiveCases,
        int negativeCases,
        int truePositives,
        int falsePositives,
        int trueNegatives,
        int falseNegatives,
        int acceptedReviewCount,
        int rejectedReviewCount,
        double precision,
        double recall
) {
}
