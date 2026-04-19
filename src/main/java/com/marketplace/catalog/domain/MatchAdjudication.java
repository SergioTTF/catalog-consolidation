package com.marketplace.catalog.domain;

import java.util.List;

public record MatchAdjudication(
        MatchAdjudicationOutcome outcome,
        Long matchedProductId,
        double confidence,
        String rationale,
        List<MatchReason> reasons
) {

    public MatchAdjudication {
        reasons = List.copyOf(reasons);
    }
}
