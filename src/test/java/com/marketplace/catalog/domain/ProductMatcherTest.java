package com.marketplace.catalog.domain;

import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductMatcherTest {

    private final ProductMatcher productMatcher = new ProductMatcher(new ProductNormalizer());

    @Test
    void autoMatchesUsingNormalizedKeyAsTheFastPath() {
        CatalogProduct catalogProduct = new CatalogProduct(10L, "Smart TV Samsung 55\"", "Samsung", "Electronics");
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-1",
                "SmartHomeStore",
                "Smart TV Samsung 55",
                "Samsung",
                "Electronics"
        );

        Map<NormalizedProductKey, CatalogProduct> index = productMatcher.indexByNormalizedKey(List.of(catalogProduct));
        MatchDecision decision = productMatcher.decideMatch(incomingProduct, index, List.of(catalogProduct));

        assertEquals(MatchDecisionType.AUTO_MATCH, decision.type());
        assertTrue(decision.matchedProduct() != null);
        assertEquals(catalogProduct.id(), decision.matchedProduct().id());
        assertEquals(1.0, decision.confidence());
        assertEquals(List.of(MatchReason.NORMALIZED_KEY_MATCH), decision.reasons());
    }

    @Test
    void autoMatchesWhenLexicalAndStructuredSignalsAreStrong() {
        CatalogProduct catalogProduct = new CatalogProduct(10L, "Samsung QLED TV 55 inch", "Samsung", "Electronics");
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-2",
                "MegaStore",
                "55 inch Samsung QLED TV",
                "Samsung",
                "Electronics"
        );

        Map<NormalizedProductKey, CatalogProduct> index = productMatcher.indexByNormalizedKey(List.of(catalogProduct));
        MatchDecision decision = productMatcher.decideMatch(incomingProduct, index, List.of(catalogProduct));

        assertEquals(MatchDecisionType.AUTO_MATCH, decision.type());
        assertTrue(decision.matchedProduct() != null);
        assertEquals(catalogProduct.id(), decision.matchedProduct().id());
        assertTrue(decision.confidence() >= 0.84);
        assertTrue(decision.reasons().contains(MatchReason.HEURISTIC_AUTO_MATCH));
    }

    @Test
    void queuesReviewWhenBrandCategoryAndModelAreCloseButVariantsDiffer() {
        CatalogProduct catalogProduct = new CatalogProduct(10L, "Smartphone Galaxy S23", "Samsung", "Electronics");
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-3",
                "MegaStore",
                "Galaxy Smartphone S23 Ultra",
                "Samsung",
                "Electronics"
        );

        Map<NormalizedProductKey, CatalogProduct> index = productMatcher.indexByNormalizedKey(List.of(catalogProduct));
        MatchDecision decision = productMatcher.decideMatch(incomingProduct, index, List.of(catalogProduct));

        assertEquals(MatchDecisionType.REVIEW_REQUIRED, decision.type());
        assertTrue(decision.matchedProduct() == null);
        assertEquals(List.of(catalogProduct.id()), decision.candidateProductIds());
        assertTrue(decision.confidence() >= 0.58);
        assertTrue(decision.reasons().contains(MatchReason.HEURISTIC_REVIEW_REQUIRED));
    }

    @Test
    void usesLlmAdjudicationForBorderlineCasesWhenTheProviderConfirmsTheMatch() {
        ProductMatcher matcher = new ProductMatcher(
                new ProductNormalizer(),
                new MatcherSettings(0.84, 0.08, 0.58, true, 3, 0.72),
                request -> Optional.of(new MatchAdjudication(
                        MatchAdjudicationOutcome.MATCH_EXISTING,
                        10L,
                        0.91,
                        "Same product family with the same key model identifiers.",
                        List.of(MatchReason.SHARED_MODEL_IDENTIFIER)
                ))
        );

        CatalogProduct catalogProduct = new CatalogProduct(10L, "Smartphone Galaxy S23", "Samsung", "Electronics");
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-3",
                "MegaStore",
                "Galaxy Smartphone S23 Ultra",
                "Samsung",
                "Electronics"
        );

        Map<NormalizedProductKey, CatalogProduct> index = matcher.indexByNormalizedKey(List.of(catalogProduct));
        MatchDecision decision = matcher.decideMatch(incomingProduct, index, List.of(catalogProduct));

        assertEquals(MatchDecisionType.AUTO_MATCH, decision.type());
        assertTrue(decision.matchedProduct() != null);
        assertEquals(catalogProduct.id(), decision.matchedProduct().id());
        assertTrue(decision.reasons().contains(MatchReason.LLM_ADJUDICATION_MATCH));
        assertTrue(decision.reasons().contains(MatchReason.LLM_ADJUDICATION_USED));
    }

    @Test
    void fallsBackDeterministicallyWhenLlmIsEnabledButNoProviderIsConfigured() {
        ProductMatcher matcher = new ProductMatcher(
                new ProductNormalizer(),
                new MatcherSettings(0.84, 0.08, 0.58, true, 3, 0.72),
                NoopMatchAdjudicator.INSTANCE
        );

        CatalogProduct catalogProduct = new CatalogProduct(10L, "Smartphone Galaxy S23", "Samsung", "Electronics");
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-3",
                "MegaStore",
                "Galaxy Smartphone S23 Ultra",
                "Samsung",
                "Electronics"
        );

        Map<NormalizedProductKey, CatalogProduct> index = matcher.indexByNormalizedKey(List.of(catalogProduct));
        MatchDecision decision = matcher.decideMatch(incomingProduct, index, List.of(catalogProduct));

        assertEquals(MatchDecisionType.REVIEW_REQUIRED, decision.type());
        assertTrue(decision.reasons().contains(MatchReason.LLM_ADJUDICATION_SKIPPED));
    }

    @Test
    void createsNewProductWhenHardConflictsBlockAClosestCandidate() {
        CatalogProduct catalogProduct = new CatalogProduct(10L, "iPhone 15 128GB", "Apple", "Electronics");
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-4",
                "MegaStore",
                "iPhone 15 256GB",
                "Apple",
                "Electronics"
        );

        Map<NormalizedProductKey, CatalogProduct> index = productMatcher.indexByNormalizedKey(List.of(catalogProduct));
        MatchDecision decision = productMatcher.decideMatch(incomingProduct, index, List.of(catalogProduct));

        assertEquals(MatchDecisionType.CREATE_NEW, decision.type());
        assertTrue(decision.matchedProduct() == null);
        assertTrue(decision.reasons().contains(MatchReason.CONFLICTING_CAPACITY));
    }

    @Test
    void exactMatchUsesOnlyTheSelectedFields() {
        CatalogProduct catalogProduct = new CatalogProduct(10L, "Kitchen Mixer Pro", "Philips", "Home");
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-5",
                "MegaStore",
                "Kitchen Mixer Pro",
                "Acme",
                "Home"
        );

        Map<NormalizedProductKey, CatalogProduct> index = productMatcher.indexByNormalizedKey(
                List.of(catalogProduct),
                EnumSet.of(MatchField.NAME)
        );
        MatchDecision decision = productMatcher.decideMatch(
                incomingProduct,
                index,
                List.of(catalogProduct),
                EnumSet.of(MatchField.NAME)
        );

        assertEquals(MatchDecisionType.AUTO_MATCH, decision.type());
        assertTrue(decision.matchedProduct() != null);
        assertEquals(catalogProduct.id(), decision.matchedProduct().id());
        assertEquals(List.of(MatchReason.NORMALIZED_KEY_MATCH), decision.reasons());
    }

    @Test
    void heuristicsStillRunAfterAnExactMissWithSelectedFields() {
        CatalogProduct catalogProduct = new CatalogProduct(10L, "Samsung QLED TV 55 inch", "Samsung", "Electronics");
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-6",
                "MegaStore",
                "55 inch Samsung QLED TV",
                "Samsung",
                "Electronics"
        );

        Map<NormalizedProductKey, CatalogProduct> index = productMatcher.indexByNormalizedKey(
                List.of(catalogProduct),
                EnumSet.of(MatchField.NAME)
        );
        MatchDecision decision = productMatcher.decideMatch(
                incomingProduct,
                index,
                List.of(catalogProduct),
                EnumSet.of(MatchField.NAME)
        );

        assertEquals(MatchDecisionType.AUTO_MATCH, decision.type());
        assertTrue(decision.matchedProduct() != null);
        assertEquals(catalogProduct.id(), decision.matchedProduct().id());
        assertTrue(decision.reasons().contains(MatchReason.HEURISTIC_AUTO_MATCH));
    }
}
