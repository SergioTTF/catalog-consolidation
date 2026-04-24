package com.marketplace.catalog.cli;

import com.marketplace.catalog.application.CatalogImportService;
import com.marketplace.catalog.application.ImportReport;
import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;
import com.marketplace.catalog.model.ProductMatchReview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class ImportCatalogCommand {

    private final CatalogImportService importService;

    public ImportCatalogCommand(CatalogImportService importService) {
        this.importService = importService;
    }

    public int run(String[] args) throws Exception {
        if (args.length == 0) {
            printUsage();
            return 1;
        }

        CatalogCliOptions.Command command = CatalogCliOptions.parse(args);

        if (command instanceof CatalogCliOptions.ImportCommand importCommand) {
            return runImport(importCommand.options());
        }
        if (command instanceof CatalogCliOptions.ListPendingReviewsCommand listCommand) {
            return runListPendingReviews(listCommand);
        }
        if (command instanceof CatalogCliOptions.ApproveMatchCommand approveMatchCommand) {
            return runApproveMatch(approveMatchCommand);
        }
        if (command instanceof CatalogCliOptions.ApproveNewProductCommand approveNewProductCommand) {
            return runApproveNewProduct(approveNewProductCommand);
        }

        throw new IllegalArgumentException("Unsupported command.");
    }

    private int runImport(ImportOptions options) throws Exception {
        validateFile(options.databasePath(), "--db");
        validateFile(options.inputPath(), "--input");

        ImportReport report = importService.importCatalog(
                options.databasePath(),
                options.inputPath(),
                options.matchFields()
        );
        printReport(report);
        return 0;
    }

    private int runListPendingReviews(CatalogCliOptions.ListPendingReviewsCommand command) throws Exception {
        validateFile(command.databasePath(), "--db");

        List<ProductMatchReview> reviews = importService.loadPendingProductMatchReviews(command.databasePath());
        System.out.println("Pending manual reviews: " + reviews.size());

        for (int index = 0; index < reviews.size(); index++) {
            ProductMatchReview review = reviews.get(index);
            System.out.println();
            System.out.println("Review " + (index + 1) + ":");
            System.out.println("Seller: " + review.sellerName());
            System.out.println("External seller product id: " + review.externalSellerProductId());
            System.out.println("Incoming product: " + formatIncomingProduct(review.incomingProduct()));
            System.out.println("Confidence score: " + String.format(Locale.ROOT, "%.2f", review.confidenceScore()));
            System.out.println("Candidate product ids: " + review.topCandidateProductIds());
            System.out.println("Reasons: " + formatReasons(review.reasons()));
        }

        return 0;
    }

    private int runApproveMatch(CatalogCliOptions.ApproveMatchCommand command) throws Exception {
        validateFile(command.databasePath(), "--db");

        CatalogProduct resolvedProduct = importService.approveMatch(
                command.databasePath(),
                command.sellerName(),
                command.externalSellerProductId(),
                command.productId()
        );
        printResolvedProduct(
                "Approved review by matching an existing product.",
                command.sellerName(),
                command.externalSellerProductId(),
                resolvedProduct
        );
        return 0;
    }

    private int runApproveNewProduct(CatalogCliOptions.ApproveNewProductCommand command) throws Exception {
        validateFile(command.databasePath(), "--db");

        CatalogProduct resolvedProduct = importService.approveNewProduct(
                command.databasePath(),
                command.sellerName(),
                command.externalSellerProductId()
        );
        printResolvedProduct(
                "Approved review by creating a new canonical product.",
                command.sellerName(),
                command.externalSellerProductId(),
                resolvedProduct
        );
        return 0;
    }

    private void validateFile(Path path, String flagName) {
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("File not found for " + flagName + ": " + path);
        }
    }

    private void printReport(ImportReport report) {
        System.out.println("Import status: " + report.status());
        System.out.println("Summary:");
        System.out.println("Processed rows: " + report.processedRows());
        System.out.println("Inserted products: " + report.insertedProducts());
        System.out.println("Matched products: " + report.matchedProducts());
        System.out.println("Queued review rows: " + report.reviewQueuedRows());
        System.out.println("Skipped rows: " + report.skippedRows());
        System.out.println("Created seller links: " + report.createdSellerLinks());
        System.out.println("Pending manual review rows: " + report.pendingReviewRows());

        if (!report.notes().isEmpty()) {
            System.out.println("Notes:");
            report.notes().forEach(note -> System.out.println(" - " + note));
        }
    }

    private void printResolvedProduct(
            String message,
            String sellerName,
            String externalSellerProductId,
            CatalogProduct resolvedProduct
    ) {
        System.out.println(message);
        System.out.println("Seller: " + sellerName);
        System.out.println("External seller product id: " + externalSellerProductId);
        System.out.println("Resolved product: " + formatCatalogProduct(resolvedProduct));
    }

    private String formatIncomingProduct(IncomingProduct incomingProduct) {
        return "%s | %s | %s".formatted(
                incomingProduct.name(),
                safeValue(incomingProduct.brand()),
                safeValue(incomingProduct.category())
        );
    }

    private String formatCatalogProduct(CatalogProduct catalogProduct) {
        return "#%d | %s | %s | %s".formatted(
                catalogProduct.id(),
                catalogProduct.name(),
                safeValue(catalogProduct.brand()),
                safeValue(catalogProduct.category())
        );
    }

    private String formatReasons(List<?> reasons) {
        if (reasons.isEmpty()) {
            return "(none)";
        }

        return reasons.stream()
                .map(Object::toString)
                .collect(Collectors.joining(", "));
    }

    private String safeValue(String value) {
        return value == null || value.isBlank() ? "(blank)" : value;
    }

    private void printUsage() {
        System.out.println("Usage:");
        System.out.println("  Copy-Item catalog.db catalog.local.db -Force");
        System.out.println("  mvn exec:java -Dexec.args=\"--db catalog.local.db --input ProductEntry.json\"");
        System.out.println("  mvn exec:java -Dexec.args=\"--db catalog.local.db --input ProductEntry.json --match-fields name,brand\"");
        System.out.println("  mvn exec:java -Dexec.args=\"review list --db catalog.local.db\"");
        System.out.println("  mvn exec:java -Dexec.args=\"review approve-match --db catalog.local.db --seller MegaStore --external-id seller-2-product-1 --product-id 2\"");
        System.out.println("  mvn exec:java -Dexec.args=\"review approve-new-product --db catalog.local.db --seller MegaStore --external-id seller-2-product-1\"");
    }
}
