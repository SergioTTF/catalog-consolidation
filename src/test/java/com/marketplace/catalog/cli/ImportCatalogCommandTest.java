package com.marketplace.catalog.cli;

import com.marketplace.catalog.application.CatalogImportService;
import com.marketplace.catalog.domain.ProductMatcher;
import com.marketplace.catalog.domain.ProductNormalizer;
import com.marketplace.catalog.persistence.SchemaMigrator;
import com.marketplace.catalog.persistence.SqliteCatalogRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportCatalogCommandTest {

    @TempDir
    Path tempDir;

    @Test
    void printsImportSummaryForValidationAndHardConflictRows() throws Exception {
        Path databaseFile = tempDir.resolve("catalog.db");
        Path inputFile = tempDir.resolve("input.json");
        Files.writeString(inputFile, """
                [
                  {
                    "Id": "seller-1-product-1",
                    "SellerName": "",
                    "Name": "",
                    "Brand": "Sony",
                    "Category": "Electronics"
                  },
                  {
                    "Id": "seller-2-product-1",
                    "SellerName": "AudioHouse",
                    "Name": "Noise Cancelling Headphones XM5",
                    "Brand": "Sony",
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
                """);

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            createProductTable(connection);
            insertProduct(connection, "Noise Cancelling Headphones XM4", "Sony", "Electronics");
        }

        ImportCatalogCommand command = new ImportCatalogCommand(createService());

        String output = captureStdout(() -> {
            int exitCode = command.run(new String[]{"--db", databaseFile.toString(), "--input", inputFile.toString()});
            assertEquals(0, exitCode);
        });

        assertTrue(output.contains("Import status: SUCCESS"));
        assertTrue(output.contains("Summary:"));
        assertTrue(output.contains("Processed rows: 3"));
        assertTrue(output.contains("Inserted products: 2"));
        assertTrue(output.contains("Matched products: 0"));
        assertTrue(output.contains("Queued review rows: 0"));
        assertTrue(output.contains("Skipped rows: 1"));
        assertTrue(output.contains("Created seller links: 2"));
        assertTrue(output.contains("Pending manual review rows: 0"));
        assertTrue(output.contains("Row 1 skipped: seller name is required, product name is required"));
    }

    @Test
    void listsPendingManualReviews() throws Exception {
        Path databaseFile = tempDir.resolve("review-list.db");
        Path inputFile = tempDir.resolve("review-list-input.json");
        writeReviewInputFile(inputFile, "Galaxy Smartphone S23 Ultra");

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            createProductTable(connection);
            insertProduct(connection, "Smart TV Samsung 55", "Samsung", "Electronics");
            insertProduct(connection, "Smartphone Galaxy S23", "Samsung", "Electronics");
        }

        CatalogImportService service = createService();
        service.importCatalog(databaseFile, inputFile);
        ImportCatalogCommand command = new ImportCatalogCommand(service);

        String output = captureStdout(() -> {
            int exitCode = command.run(new String[]{"review", "list", "--db", databaseFile.toString()});
            assertEquals(0, exitCode);
        });

        assertTrue(output.contains("Pending manual reviews: 1"));
        assertTrue(output.contains("Seller: MegaStore"));
        assertTrue(output.contains("External seller product id: seller-2-product-1"));
        assertTrue(output.contains("Incoming product: Galaxy Smartphone S23 Ultra | Samsung | Electronics"));
        assertTrue(output.contains("Candidate product ids: [2"));
        assertTrue(output.contains("Reasons:"));
    }

    @Test
    void approvesExistingProductReviewsFromTheCli() throws Exception {
        Path databaseFile = tempDir.resolve("review-approve-match.db");
        Path inputFile = tempDir.resolve("review-approve-match-input.json");
        writeReviewInputFile(inputFile, "Galaxy Smartphone S23 Ultra");

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            createProductTable(connection);
            insertProduct(connection, "Smart TV Samsung 55", "Samsung", "Electronics");
            insertProduct(connection, "Smartphone Galaxy S23", "Samsung", "Electronics");
        }

        CatalogImportService service = createService();
        service.importCatalog(databaseFile, inputFile);
        ImportCatalogCommand command = new ImportCatalogCommand(service);

        String output = captureStdout(() -> {
            int exitCode = command.run(new String[]{
                    "review",
                    "approve-match",
                    "--db", databaseFile.toString(),
                    "--seller", "MegaStore",
                    "--external-id", "seller-2-product-1",
                    "--product-id", "2"
            });
            assertEquals(0, exitCode);
        });

        assertTrue(output.contains("Approved review by matching an existing product."));
        assertTrue(output.contains("Resolved product: #2 | Smartphone Galaxy S23 | Samsung | Electronics"));

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            assertEquals("APPROVED_MATCH", readReviewStatus(connection, "MegaStore", "seller-2-product-1"));
            assertEquals(2L, readResolvedProductId(connection, "MegaStore", "seller-2-product-1"));
            assertEquals(2L, countRows(connection, "SellerProduct"));
        }
    }

    @Test
    void approvesNewProductReviewsFromTheCli() throws Exception {
        Path databaseFile = tempDir.resolve("review-approve-new.db");
        Path inputFile = tempDir.resolve("review-approve-new-input.json");
        writeSingleReviewInputFile(inputFile, "Galaxy Smartphone S23 Ultra");

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            createProductTable(connection);
            insertProduct(connection, "Smartphone Galaxy S23", "Samsung", "Electronics");
        }

        CatalogImportService service = createService();
        service.importCatalog(databaseFile, inputFile);
        ImportCatalogCommand command = new ImportCatalogCommand(service);

        String output = captureStdout(() -> {
            int exitCode = command.run(new String[]{
                    "review",
                    "approve-new-product",
                    "--db", databaseFile.toString(),
                    "--seller", "MegaStore",
                    "--external-id", "seller-2-product-1"
            });
            assertEquals(0, exitCode);
        });

        assertTrue(output.contains("Approved review by creating a new canonical product."));
        assertTrue(output.contains("Resolved product: #2 | Galaxy Smartphone S23 Ultra | Samsung | Electronics"));

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            assertEquals("APPROVED_NEW_PRODUCT", readReviewStatus(connection, "MegaStore", "seller-2-product-1"));
            assertEquals(2L, readResolvedProductId(connection, "MegaStore", "seller-2-product-1"));
            assertEquals(2L, countRows(connection, "Product"));
            assertEquals(1L, countRows(connection, "SellerProduct"));
        }
    }

    @Test
    void printsSafeUsageInstructionsWhenNoArgumentsAreProvided() throws Exception {
        ImportCatalogCommand command = new ImportCatalogCommand(createService());

        String output = captureStdout(() -> {
            int exitCode = command.run(new String[0]);
            assertEquals(1, exitCode);
        });

        assertTrue(output.contains("Copy-Item catalog.db catalog.local.db -Force"));
        assertTrue(output.contains("--db catalog.local.db --input ProductEntry.json"));
        assertTrue(output.contains("--match-fields name,brand"));
        assertTrue(output.contains("review list --db catalog.local.db"));
        assertTrue(output.contains("review approve-match"));
        assertTrue(output.contains("review approve-new-product"));
        assertFalse(output.contains("--db catalog.db --input ProductEntry.json"));
    }

    @Test
    void importsUsingSelectedExactMatchFields() throws Exception {
        Path databaseFile = tempDir.resolve("match-fields-name-only.db");
        Path inputFile = tempDir.resolve("match-fields-name-only-input.json");
        Files.writeString(inputFile, """
                [
                  {
                    "Id": "seller-1-product-1",
                    "SellerName": "MegaStore",
                    "Name": "Kitchen Mixer Pro",
                    "Brand": "Acme",
                    "Category": "Home"
                  }
                ]
                """);

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            createProductTable(connection);
            insertProduct(connection, "Kitchen Mixer Pro", "Philips", "Home");
        }

        ImportCatalogCommand command = new ImportCatalogCommand(createService());

        String output = captureStdout(() -> {
            int exitCode = command.run(new String[]{
                    "--db", databaseFile.toString(),
                    "--input", inputFile.toString(),
                    "--match-fields", "name"
            });
            assertEquals(0, exitCode);
        });

        assertTrue(output.contains("Matched products: 1"));
        assertTrue(output.contains("Inserted products: 0"));
        assertTrue(output.contains("Queued review rows: 0"));

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            assertEquals(1L, countRows(connection, "Product"));
            assertEquals(1L, countRows(connection, "SellerProduct"));
        }
    }

    @Test
    void heuristicsStillApplyWhenSelectedExactFieldsMiss() throws Exception {
        Path databaseFile = tempDir.resolve("match-fields-heuristics.db");
        Path inputFile = tempDir.resolve("match-fields-heuristics-input.json");
        Files.writeString(inputFile, """
                [
                  {
                    "Id": "seller-1-product-1",
                    "SellerName": "MegaStore",
                    "Name": "55 inch Samsung QLED TV",
                    "Brand": "Samsung",
                    "Category": "Electronics"
                  }
                ]
                """);

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            createProductTable(connection);
            insertProduct(connection, "Samsung QLED TV 55 inch", "Samsung", "Electronics");
        }

        ImportCatalogCommand command = new ImportCatalogCommand(createService());

        String output = captureStdout(() -> {
            int exitCode = command.run(new String[]{
                    "--db", databaseFile.toString(),
                    "--input", inputFile.toString(),
                    "--match-fields", "name"
            });
            assertEquals(0, exitCode);
        });

        assertTrue(output.contains("Matched products: 1"));
        assertTrue(output.contains("Inserted products: 0"));
        assertTrue(output.contains("Queued review rows: 0"));

        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath())) {
            assertEquals(1L, countRows(connection, "Product"));
            assertEquals(1L, countRows(connection, "SellerProduct"));
        }
    }

    private CatalogImportService createService() {
        return new CatalogImportService(
                new SqliteCatalogRepository(),
                new ProductMatcher(new ProductNormalizer()),
                new SchemaMigrator()
        );
    }

    private String captureStdout(CheckedRunnable action) throws Exception {
        PrintStream originalOut = System.out;
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (PrintStream capture = new PrintStream(buffer)) {
            System.setOut(capture);
            action.run();
        } finally {
            System.setOut(originalOut);
        }
        return buffer.toString();
    }

    private void writeReviewInputFile(Path inputFile, String reviewRowName) throws Exception {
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
                  }
                ]
                """.formatted(reviewRowName));
    }

    private void writeSingleReviewInputFile(Path inputFile, String reviewRowName) throws Exception {
        Files.writeString(inputFile, """
                [
                  {
                    "Id": "seller-2-product-1",
                    "SellerName": "MegaStore",
                    "Name": "%s",
                    "Brand": "Samsung",
                    "Category": "Electronics"
                  }
                ]
                """.formatted(reviewRowName));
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

    private String readReviewStatus(Connection connection, String sellerName, String externalSellerProductId)
            throws SQLException {
        String sql = """
                SELECT Status
                FROM ProductMatchReview
                WHERE SellerName = ?
                  AND ExternalSellerProductId = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sellerName);
            statement.setString(2, externalSellerProductId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new SQLException("Expected review row was not found.");
                }

                return resultSet.getString(1);
            }
        }
    }

    private long readResolvedProductId(Connection connection, String sellerName, String externalSellerProductId)
            throws SQLException {
        String sql = """
                SELECT ResolvedProductId
                FROM ProductMatchReview
                WHERE SellerName = ?
                  AND ExternalSellerProductId = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sellerName);
            statement.setString(2, externalSellerProductId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new SQLException("Expected review row was not found.");
                }

                return resultSet.getLong(1);
            }
        }
    }

    @FunctionalInterface
    private interface CheckedRunnable {
        void run() throws Exception;
    }
}
