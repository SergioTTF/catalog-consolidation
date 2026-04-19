package com.marketplace.catalog.application;

import com.marketplace.catalog.domain.ProductMatcher;
import com.marketplace.catalog.domain.ProductNormalizer;
import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.ProductMatchReview;
import com.marketplace.catalog.model.ProductMatchReviewStatus;
import com.marketplace.catalog.persistence.SchemaMigrator;
import com.marketplace.catalog.persistence.SqliteCatalogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogImportServiceTest {

    private final CatalogImportService importService = new CatalogImportService(
            new SqliteCatalogRepository(),
            new ProductMatcher(new ProductNormalizer()),
            new SchemaMigrator()
    );

    @TempDir
    Path tempDir;

    @Test
    void importsProductsQueuesReviewsAndRemainsIdempotentAcrossRepeatedRuns() throws Exception {
        Path databaseFile = tempDir.resolve("catalog.db");
        Path firstInputFile = tempDir.resolve("input-1.json");
        Path secondInputFile = tempDir.resolve("input-2.json");
        writeInputFile(firstInputFile, "Galaxy Smartphone S23 Ultra");
        writeInputFile(secondInputFile, "Galaxy Smartphone S23 Ultra Updated");

        try (Connection connection = openConnection(databaseFile)) {
            createProductTable(connection);
            insertProduct(connection, "Smart TV Samsung 55", "Samsung", "Electronics");
            insertProduct(connection, "Smartphone Galaxy S23", "Samsung", "Electronics");
        }

        ImportReport firstRun = importService.importCatalog(databaseFile, firstInputFile);

        assertEquals("SUCCESS", firstRun.status());
        assertEquals(3, firstRun.processedRows());
        assertEquals(1, firstRun.insertedProducts());
        assertEquals(1, firstRun.matchedProducts());
        assertEquals(1, firstRun.reviewQueuedRows());
        assertEquals(0, firstRun.skippedRows());
        assertEquals(2, firstRun.createdSellerLinks());
        assertEquals(1, firstRun.pendingReviewRows());
        assertTrue(firstRun.notes().stream().anyMatch(note -> note.contains("manual review")));

        try (Connection connection = openConnection(databaseFile)) {
            assertEquals(3, countRows(connection, "Product"));
            assertEquals(2, countRows(connection, "SellerProduct"));
            assertEquals(1, countRows(connection, "ProductMatchReview"));
            assertEquals(
                    "Galaxy Smartphone S23 Ultra",
                    pendingReview(connection).incomingProduct().name()
            );
            assertEquals(ProductMatchReviewStatus.PENDING, pendingReview(connection).status());
            assertNull(pendingReview(connection).reviewOutcome());
        }

        importService.approveMatch(
                databaseFile,
                "MegaStore",
                "seller-2-product-1",
                2L
        );

        ImportReport secondRun = importService.importCatalog(databaseFile, secondInputFile);

        assertEquals("SUCCESS", secondRun.status());
        assertEquals(3, secondRun.processedRows());
        assertEquals(0, secondRun.insertedProducts());
        assertEquals(2, secondRun.matchedProducts());
        assertEquals(0, secondRun.reviewQueuedRows());
        assertEquals(3, secondRun.skippedRows());
        assertEquals(0, secondRun.createdSellerLinks());
        assertEquals(0, secondRun.pendingReviewRows());
        assertTrue(secondRun.notes().stream().anyMatch(note -> note.contains("duplicate seller link")));

        try (Connection connection = openConnection(databaseFile)) {
            assertEquals(3, countRows(connection, "Product"));
            assertEquals(3, countRows(connection, "SellerProduct"));
            assertEquals(1, countRows(connection, "ProductMatchReview"));
            assertEquals(
                    "Galaxy Smartphone S23 Ultra",
                    review(connection, "MegaStore", "seller-2-product-1").incomingProduct().name()
            );
            assertEquals(ProductMatchReviewStatus.APPROVED_MATCH, review(connection, "MegaStore", "seller-2-product-1").status());
            assertEquals(2L, review(connection, "MegaStore", "seller-2-product-1").resolvedProductId());
            assertNotNull(review(connection, "MegaStore", "seller-2-product-1").resolvedAtUtc());
            assertEquals("MATCH_ACCEPTED", review(connection, "MegaStore", "seller-2-product-1").reviewOutcome().name());
        }
    }

    @Test
    void approvesNewProductReviewsByCreatingCanonicalProductsOnce() throws Exception {
        Path databaseFile = tempDir.resolve("catalog-new-product.db");
        Path inputFile = tempDir.resolve("input-new-product.json");
        Files.writeString(inputFile, """
                [
                  {
                    "Id": "seller-2-product-1",
                    "SellerName": "MegaStore",
                    "Name": "Galaxy Smartphone S23 Ultra",
                    "Brand": "Samsung",
                    "Category": "Electronics"
                  }
                ]
                """);

        try (Connection connection = openConnection(databaseFile)) {
            createProductTable(connection);
            insertProduct(connection, "Galaxy Smartphone S23", "Samsung", "Electronics");
        }

        ImportReport firstRun = importService.importCatalog(databaseFile, inputFile);

        assertEquals(1, firstRun.processedRows());
        assertEquals(0, firstRun.insertedProducts());
        assertEquals(0, firstRun.matchedProducts());
        assertEquals(1, firstRun.reviewQueuedRows());
        assertEquals(0, firstRun.skippedRows());
        assertEquals(0, firstRun.createdSellerLinks());
        assertEquals(1, firstRun.pendingReviewRows());

        CatalogProduct approvedProduct = importService.approveNewProduct(
                databaseFile,
                "MegaStore",
                "seller-2-product-1"
        );

        assertEquals("Galaxy Smartphone S23 Ultra", approvedProduct.name());

        try (Connection connection = openConnection(databaseFile)) {
            assertEquals(2, countRows(connection, "Product"));
            assertEquals(1, countRows(connection, "SellerProduct"));
            assertEquals(ProductMatchReviewStatus.APPROVED_NEW_PRODUCT, review(connection, "MegaStore", "seller-2-product-1").status());
            assertEquals(approvedProduct.id(), review(connection, "MegaStore", "seller-2-product-1").resolvedProductId());
            assertNotNull(review(connection, "MegaStore", "seller-2-product-1").resolvedAtUtc());
            assertEquals("MATCH_REJECTED", review(connection, "MegaStore", "seller-2-product-1").reviewOutcome().name());
        }

        ImportReport secondRun = importService.importCatalog(databaseFile, inputFile);

        assertEquals(0, secondRun.insertedProducts());
        assertEquals(0, secondRun.matchedProducts());
        assertEquals(0, secondRun.reviewQueuedRows());
        assertEquals(1, secondRun.skippedRows());
        assertEquals(0, secondRun.createdSellerLinks());
        assertEquals(0, secondRun.pendingReviewRows());

        try (Connection connection = openConnection(databaseFile)) {
            assertEquals(2, countRows(connection, "Product"));
            assertEquals(1, countRows(connection, "SellerProduct"));
        }
    }

    @Test
    void resolvedReviewsAreNotAutoAppliedDuringReprocessing() throws Exception {
        Path databaseFile = tempDir.resolve("catalog-resolved-review.db");
        Path inputFile = tempDir.resolve("input-resolved-review.json");
        Files.writeString(inputFile, """
                [
                  {
                    "Id": "seller-2-product-1",
                    "SellerName": "MegaStore",
                    "Name": "Galaxy Smartphone S23 Ultra",
                    "Brand": "Samsung",
                    "Category": "Electronics"
                  }
                ]
                """);

        try (Connection connection = openConnection(databaseFile)) {
            createProductTable(connection);
            insertProduct(connection, "Galaxy Smartphone S23", "Samsung", "Electronics");
        }

        ImportReport firstRun = importService.importCatalog(databaseFile, inputFile);

        assertEquals(1, firstRun.reviewQueuedRows());
        assertEquals(1, firstRun.pendingReviewRows());

        try (Connection connection = openConnection(databaseFile)) {
            importService.catalogRepository().resolvePendingProductMatchReview(
                    connection,
                    "MegaStore",
                    "seller-2-product-1"
            );
        }

        ImportReport secondRun = importService.importCatalog(databaseFile, inputFile);

        assertEquals("SUCCESS", secondRun.status());
        assertEquals(1, secondRun.processedRows());
        assertEquals(0, secondRun.insertedProducts());
        assertEquals(0, secondRun.matchedProducts());
        assertEquals(0, secondRun.reviewQueuedRows());
        assertEquals(0, secondRun.skippedRows());
        assertEquals(0, secondRun.createdSellerLinks());
        assertEquals(0, secondRun.pendingReviewRows());

        try (Connection connection = openConnection(databaseFile)) {
            assertEquals(1, countRows(connection, "Product"));
            assertEquals(0, countRows(connection, "SellerProduct"));
            ProductMatchReview review = review(connection, "MegaStore", "seller-2-product-1");
            assertEquals(ProductMatchReviewStatus.RESOLVED, review.status());
            assertNull(review.resolvedProductId());
            assertNotNull(review.resolvedAtUtc());
            assertNull(review.reviewOutcome());
        }
    }

    @Test
    void skipsMalformedRowsAndReportsValidationProblems() throws Exception {
        Path databaseFile = tempDir.resolve("invalid.db");
        Path inputFile = tempDir.resolve("invalid-input.json");
        Files.writeString(inputFile, """
                [
                  {
                    "Id": "seller-1-product-1",
                    "SellerName": "",
                    "Name": "   ",
                    "Brand": "Sony",
                    "Category": "Electronics"
                  },
                  {
                    "Id": "seller-2-product-1",
                    "SellerName": "AudioHouse",
                    "Name": "Noise Cancelling Headphones XM5",
                    "Brand": "Sony",
                    "Category": "Electronics"
                  }
                ]
                """);

        try (Connection connection = openConnection(databaseFile)) {
            createProductTable(connection);
        }

        ImportReport report = importService.importCatalog(databaseFile, inputFile);

        assertEquals("SUCCESS", report.status());
        assertEquals(2, report.processedRows());
        assertEquals(1, report.insertedProducts());
        assertEquals(0, report.matchedProducts());
        assertEquals(0, report.reviewQueuedRows());
        assertEquals(1, report.skippedRows());
        assertEquals(1, report.createdSellerLinks());
        assertTrue(report.notes().stream().anyMatch(note -> note.contains("seller name is required")));
        assertTrue(report.notes().stream().anyMatch(note -> note.contains("product name is required")));
    }

    private void writeInputFile(Path inputFile, String reviewRowName) throws Exception {
        Files.writeString(inputFile, """
                [
                  {
                    "Id": "seller-1-product-1",
                    "SellerName": "MegaStore",
                    "Name": "Smart TV Samsung 55",
                    "Brand": "Samsung",
                    "Category": "Electronics"
                  },
                  {
                    "Id": "seller-2-product-1",
                    "SellerName": "MegaStore",
                    "Name": "%s",
                    "Brand": "Samsung",
                    "Category": "Electronics"
                  },
                  {
                    "Id": "seller-3-product-1",
                    "SellerName": "RetroShop",
                    "Name": "Kitchen Mixer Pro",
                    "Brand": "Philips",
                    "Category": "Home"
                  }
                ]
                """.formatted(reviewRowName));
    }

    private Connection openConnection(Path databaseFile) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
    }

    private void createProductTable(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE Product (
                        Id INTEGER PRIMARY KEY AUTOINCREMENT,
                        Name TEXT NOT NULL,
                        Brand TEXT NOT NULL,
                        Category TEXT NOT NULL
                    )
                    """);
        }
    }

    private void insertProduct(Connection connection, String name, String brand, String category) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "INSERT INTO Product (Name, Brand, Category) VALUES ('"
                            + name + "', '"
                            + brand + "', '"
                            + category + "')"
            );
        }
    }

    private long countRows(Connection connection, String tableName) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM " + tableName)) {
            if (!resultSet.next()) {
                throw new SQLException("Failed to count rows for table " + tableName);
            }

            return resultSet.getLong(1);
        }
    }

    private ProductMatchReview pendingReview(Connection connection) throws SQLException {
        return importService.catalogRepository().loadPendingProductMatchReviews(connection).get(0);
    }

    private ProductMatchReview review(Connection connection, String sellerName, String externalSellerProductId)
            throws SQLException {
        return importService.catalogRepository()
                .findProductMatchReview(connection, sellerName, externalSellerProductId)
                .orElseThrow();
    }
}
