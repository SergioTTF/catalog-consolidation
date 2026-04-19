package com.marketplace.catalog.domain;

import com.marketplace.catalog.model.IncomingProduct;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProductNormalizerTest {

    private final ProductNormalizer productNormalizer = new ProductNormalizer();

    @Test
    void normalizesSpacingAndPunctuation() {
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-1",
                "MegaStore",
                "Tablet iPad Pro 12.9''",
                "Apple",
                "Tablets"
        );

        NormalizedProductKey key = productNormalizer.normalize(incomingProduct);

        assertEquals("tablet ipad pro 12 9", key.name());
        assertEquals("apple", key.brand());
        assertEquals("tablets", key.category());
    }

    @Test
    void normalizesBlankValuesToEmptyStrings() {
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-2",
                "MegaStore",
                "USB Flash Drive  128GB",
                null,
                ""
        );

        NormalizedProductKey key = productNormalizer.normalize(incomingProduct);

        assertEquals("usb flash drive 128gb", key.name());
        assertEquals("", key.brand());
        assertEquals("", key.category());
    }

    @Test
    void normalizesCaseAndAccents() {
        IncomingProduct incomingProduct = new IncomingProduct(
                "incoming-3",
                "MegaStore",
                "C\u00e2mera Canon \u00c9OS R6",
                "C\u00c1NON",
                "Photogr\u00e1phy"
        );

        NormalizedProductKey key = productNormalizer.normalize(incomingProduct);

        assertEquals("camera canon eos r6", key.name());
        assertEquals("canon", key.brand());
        assertEquals("photography", key.category());
    }
}
