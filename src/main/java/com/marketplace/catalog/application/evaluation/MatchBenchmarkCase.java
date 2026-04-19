package com.marketplace.catalog.application.evaluation;

import com.marketplace.catalog.domain.MatchAdjudication;
import com.marketplace.catalog.domain.MatcherSettings;
import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;
import com.marketplace.catalog.model.ProductMatchReviewOutcome;

import java.util.List;

public record MatchBenchmarkCase(
        String name,
        MatchEvaluationStage stage,
        IncomingProduct incomingProduct,
        List<CatalogProduct> catalogProducts,
        boolean expectedMatch,
        Long expectedMatchedProductId,
        MatchAdjudication llmAdjudication,
        ProductMatchReviewOutcome reviewOutcome,
        MatcherSettings matcherSettings
) {

    public MatchBenchmarkCase {
        catalogProducts = catalogProducts == null ? List.of() : List.copyOf(catalogProducts);
    }
}
