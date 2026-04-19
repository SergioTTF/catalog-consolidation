package com.marketplace.catalog.model;

import com.marketplace.catalog.domain.MatchReason;

import java.util.List;

public record ProductMatchReview(
        String sellerName,
        String externalSellerProductId,
        IncomingProduct incomingProduct,
        List<Long> topCandidateProductIds,
        double confidenceScore,
        List<MatchReason> reasons,
        ProductMatchReviewStatus status,
        Long resolvedProductId,
        String resolvedAtUtc,
        ProductMatchReviewOutcome reviewOutcome
) {

    public ProductMatchReview {
        topCandidateProductIds = List.copyOf(topCandidateProductIds);
        reasons = List.copyOf(reasons);
    }

    public static ProductMatchReview pending(
            String sellerName,
            String externalSellerProductId,
            IncomingProduct incomingProduct,
            List<Long> topCandidateProductIds,
            double confidenceScore,
            List<MatchReason> reasons
    ) {
        return new ProductMatchReview(
                sellerName,
                externalSellerProductId,
                incomingProduct,
                topCandidateProductIds,
                confidenceScore,
                reasons,
                ProductMatchReviewStatus.PENDING,
                null,
                null,
                null
        );
    }

    public static ProductMatchReview approvedMatch(
            String sellerName,
            String externalSellerProductId,
            IncomingProduct incomingProduct,
            List<Long> topCandidateProductIds,
            double confidenceScore,
            List<MatchReason> reasons,
            long resolvedProductId,
            String resolvedAtUtc
    ) {
        return new ProductMatchReview(
                sellerName,
                externalSellerProductId,
                incomingProduct,
                topCandidateProductIds,
                confidenceScore,
                reasons,
                ProductMatchReviewStatus.APPROVED_MATCH,
                resolvedProductId,
                resolvedAtUtc,
                ProductMatchReviewOutcome.MATCH_ACCEPTED
        );
    }

    public static ProductMatchReview approvedNewProduct(
            String sellerName,
            String externalSellerProductId,
            IncomingProduct incomingProduct,
            List<Long> topCandidateProductIds,
            double confidenceScore,
            List<MatchReason> reasons,
            long resolvedProductId,
            String resolvedAtUtc
    ) {
        return new ProductMatchReview(
                sellerName,
                externalSellerProductId,
                incomingProduct,
                topCandidateProductIds,
                confidenceScore,
                reasons,
                ProductMatchReviewStatus.APPROVED_NEW_PRODUCT,
                resolvedProductId,
                resolvedAtUtc,
                ProductMatchReviewOutcome.MATCH_REJECTED
        );
    }
}
