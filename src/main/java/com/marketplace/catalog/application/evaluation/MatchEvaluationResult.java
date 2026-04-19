package com.marketplace.catalog.application.evaluation;

import com.marketplace.catalog.domain.MatchDecisionType;
import com.marketplace.catalog.domain.MatchReason;
import com.marketplace.catalog.model.ProductMatchReviewOutcome;

import java.util.List;

public record MatchEvaluationResult(
        String name,
        MatchEvaluationStage expectedStage,
        MatchEvaluationStage observedStage,
        MatchDecisionType decisionType,
        boolean expectedMatch,
        boolean predictedMatch,
        boolean correct,
        Long expectedMatchedProductId,
        Long predictedMatchedProductId,
        ProductMatchReviewOutcome reviewOutcome,
        List<MatchReason> reasons
) {

    public MatchEvaluationResult {
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }
}
