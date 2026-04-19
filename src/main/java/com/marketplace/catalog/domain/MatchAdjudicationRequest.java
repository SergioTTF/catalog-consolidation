package com.marketplace.catalog.domain;

import com.marketplace.catalog.model.IncomingProduct;

import java.util.List;

public record MatchAdjudicationRequest(
        IncomingProduct incomingProduct,
        List<MatchAdjudicationCandidate> candidates,
        double bestDeterministicScore
) {

    public MatchAdjudicationRequest {
        candidates = List.copyOf(candidates);
    }
}
