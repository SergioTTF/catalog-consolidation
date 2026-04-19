package com.marketplace.catalog.domain;

import com.marketplace.catalog.model.CatalogProduct;

import java.util.List;

public record MatchAdjudicationCandidate(
        CatalogProduct product,
        double score,
        List<MatchReason> reasons,
        List<MatchReason> hardConflicts
) {

    public MatchAdjudicationCandidate {
        reasons = List.copyOf(reasons);
        hardConflicts = List.copyOf(hardConflicts);
    }
}
