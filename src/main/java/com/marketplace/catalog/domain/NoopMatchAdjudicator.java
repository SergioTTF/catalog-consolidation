package com.marketplace.catalog.domain;

import java.util.Optional;

public enum NoopMatchAdjudicator implements MatchAdjudicator {
    INSTANCE;

    @Override
    public Optional<MatchAdjudication> adjudicate(MatchAdjudicationRequest request) {
        return Optional.empty();
    }
}
