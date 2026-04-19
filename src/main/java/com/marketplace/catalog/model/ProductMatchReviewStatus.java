package com.marketplace.catalog.model;

public enum ProductMatchReviewStatus {
    PENDING,
    APPROVED_MATCH,
    APPROVED_NEW_PRODUCT,
    RESOLVED;

    public boolean isPending() {
        return this == PENDING;
    }

    public boolean isApproved() {
        return this == APPROVED_MATCH || this == APPROVED_NEW_PRODUCT;
    }
}
