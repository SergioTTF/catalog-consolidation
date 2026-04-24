package com.marketplace.catalog.domain;

import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class ProductNormalizer {

    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");
    private static final Pattern MULTIPLE_SPACES = Pattern.compile("\\s+");

    public NormalizedProductKey normalize(IncomingProduct incomingProduct) {
        return normalize(incomingProduct, MatchField.defaultSelection());
    }

    public NormalizedProductKey normalize(IncomingProduct incomingProduct, Set<MatchField> matchFields) {
        Set<MatchField> normalizedFields = MatchField.immutableCopy(matchFields);
        return new NormalizedProductKey(
                normalizedFields.contains(MatchField.NAME) ? normalizeValue(incomingProduct.name()) : "",
                normalizedFields.contains(MatchField.BRAND) ? normalizeValue(incomingProduct.brand()) : "",
                normalizedFields.contains(MatchField.CATEGORY) ? normalizeValue(incomingProduct.category()) : ""
        );
    }

    public NormalizedProductKey normalize(CatalogProduct catalogProduct) {
        return normalize(catalogProduct, MatchField.defaultSelection());
    }

    public NormalizedProductKey normalize(CatalogProduct catalogProduct, Set<MatchField> matchFields) {
        Set<MatchField> normalizedFields = MatchField.immutableCopy(matchFields);
        return new NormalizedProductKey(
                normalizedFields.contains(MatchField.NAME) ? normalizeValue(catalogProduct.name()) : "",
                normalizedFields.contains(MatchField.BRAND) ? normalizeValue(catalogProduct.brand()) : "",
                normalizedFields.contains(MatchField.CATEGORY) ? normalizeValue(catalogProduct.category()) : ""
        );
    }

    String normalizeValue(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }

        String normalized = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .trim();

        normalized = NON_ALPHANUMERIC.matcher(normalized).replaceAll(" ");
        normalized = MULTIPLE_SPACES.matcher(normalized).replaceAll(" ").trim();
        return normalized;
    }
}
