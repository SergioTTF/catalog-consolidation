package com.marketplace.catalog.domain;

import com.marketplace.catalog.model.CatalogProduct;

import java.util.List;

public record MatchDecision(
        MatchDecisionType type,
        CatalogProduct matchedProduct,
        double confidence,
        List<MatchReason> reasons,
        List<Long> candidateProductIds
) {

    public MatchDecision {
        reasons = List.copyOf(reasons);
        candidateProductIds = List.copyOf(candidateProductIds);
    }

    public static MatchDecision autoMatch(CatalogProduct matchedProduct, double confidence, List<MatchReason> reasons) {
        return new MatchDecision(MatchDecisionType.AUTO_MATCH, matchedProduct, confidence, reasons, List.of());
    }

    public static MatchDecision createNew(double confidence, List<MatchReason> reasons) {
        return new MatchDecision(MatchDecisionType.CREATE_NEW, null, confidence, reasons, List.of());
    }

    public static MatchDecision reviewRequired(
            List<Long> candidateProductIds,
            double confidence,
            List<MatchReason> reasons
    ) {
        return new MatchDecision(MatchDecisionType.REVIEW_REQUIRED, null, confidence, reasons, candidateProductIds);
    }
}
