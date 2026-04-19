package com.marketplace.catalog.application;

import java.util.List;

public record ImportReport(
        String status,
        int processedRows,
        int insertedProducts,
        int matchedProducts,
        int reviewQueuedRows,
        int skippedRows,
        int createdSellerLinks,
        int pendingReviewRows,
        List<String> notes
) {
}
