package com.marketplace.catalog.domain;

import java.util.Optional;

@FunctionalInterface
public interface MatchAdjudicator {

    Optional<MatchAdjudication> adjudicate(MatchAdjudicationRequest request);
}
