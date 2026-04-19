package com.marketplace.catalog.domain;

import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class ProductNormalizer {

    private static final Pattern NON_ALPHANUMERIC = Pattern.compile("[^a-z0-9]+");
    private static final Pattern MULTIPLE_SPACES = Pattern.compile("\\s+");

    public NormalizedProductKey normalize(IncomingProduct incomingProduct) {
        return new NormalizedProductKey(
                normalizeValue(incomingProduct.name()),
                normalizeValue(incomingProduct.brand()),
                normalizeValue(incomingProduct.category())
        );
    }

    public NormalizedProductKey normalize(CatalogProduct catalogProduct) {
        return new NormalizedProductKey(
                normalizeValue(catalogProduct.name()),
                normalizeValue(catalogProduct.brand()),
                normalizeValue(catalogProduct.category())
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
