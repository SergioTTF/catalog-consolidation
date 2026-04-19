package com.marketplace.catalog.model;

import com.fasterxml.jackson.annotation.JsonProperty;

public record IncomingProduct(
        @JsonProperty("Id") String id,
        @JsonProperty("SellerName") String sellerName,
        @JsonProperty("Name") String name,
        @JsonProperty("Brand") String brand,
        @JsonProperty("Category") String category
) {
}

