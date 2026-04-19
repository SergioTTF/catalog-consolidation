package com.marketplace.catalog.persistence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SchemaMigratorTest {

    private final SchemaMigrator schemaMigrator = new SchemaMigrator();

    @TempDir
    Path tempDir;

    @Test
    void createsSellerProductTableWithTextExternalIdAndUniqueness() throws SQLException {
        Path databaseFile = tempDir.resolve("fresh.db");

        try (Connection connection = openConnection(databaseFile)) {
            schemaMigrator.migrate(connection);

            assertTrue(columnExists(connection, "SellerProduct", "ExternalSellerProductId"));
            assertTrue(uniqueIndexExists(connection));
            assertTrue(columnExists(connection, "ProductMatchReview", "IncomingProductJson"));
            assertTrue(columnExists(connection, "ProductMatchReview", "ResolvedProductId"));
            assertTrue(columnExists(connection, "ProductMatchReview", "ResolvedAtUtc"));
            assertTrue(columnExists(connection, "ProductMatchReview", "ReviewOutcome"));
            assertTrue(reviewUniqueIndexExists(connection));
        }
    }

    @Test
    void rebuildsLegacySellerProductTableAndPreservesRows() throws SQLException {
        Path databaseFile = tempDir.resolve("legacy.db");

        try (Connection connection = openConnection(databaseFile)) {
            createLegacySellerProductTable(connection);
            insertLegacyRow(connection, 42L, "Seller A", 7L);

            schemaMigrator.migrate(connection);

            assertTrue(columnExists(connection, "SellerProduct", "ExternalSellerProductId"));
            assertEquals("42", readExternalSellerProductId(connection, "Seller A"));
            assertTrue(uniqueIndexExists(connection));
            assertTrue(columnExists(connection, "ProductMatchReview", "IncomingProductJson"));
            assertTrue(columnExists(connection, "ProductMatchReview", "ResolvedProductId"));
            assertTrue(columnExists(connection, "ProductMatchReview", "ResolvedAtUtc"));
            assertTrue(columnExists(connection, "ProductMatchReview", "ReviewOutcome"));
            assertTrue(reviewUniqueIndexExists(connection));
            assertThrows(SQLException.class, () -> insertSellerProduct(
                    connection,
                    "Seller A",
                    8L,
                    "42"
            ));
        }
    }

    @Test
    void migratesProvidedStarterDatabaseFile() throws Exception {
        Path starterDatabase = Path.of(System.getProperty("user.dir")).resolve("catalog.db");
        Path databaseFile = tempDir.resolve("starter-copy.db");
        Files.copy(starterDatabase, databaseFile, StandardCopyOption.REPLACE_EXISTING);

        try (Connection connection = openConnection(databaseFile)) {
            boolean hadSellerProductTableBefore = columnExists(connection, "SellerProduct", "SellerProductId")
                    || columnExists(connection, "SellerProduct", "SellerName")
                    || columnExists(connection, "SellerProduct", "ProductId")
                    || columnExists(connection, "SellerProduct", "ExternalSellerProductId");
            long sellerProductRowCountBefore = hadSellerProductTableBefore ? countRows(connection, "SellerProduct") : 0L;
            boolean hadExternalIdColumnBefore = columnExists(connection, "SellerProduct", "ExternalSellerProductId");

            schemaMigrator.migrate(connection);

            assertTrue(columnExists(connection, "SellerProduct", "ExternalSellerProductId"));
            assertTrue(uniqueIndexExists(connection));
            assertTrue(columnExists(connection, "ProductMatchReview", "IncomingProductJson"));
            assertTrue(columnExists(connection, "ProductMatchReview", "ResolvedProductId"));
            assertTrue(columnExists(connection, "ProductMatchReview", "ResolvedAtUtc"));
            assertTrue(columnExists(connection, "ProductMatchReview", "ReviewOutcome"));
            assertTrue(reviewUniqueIndexExists(connection));
            assertEquals(
                    hadSellerProductTableBefore ? sellerProductRowCountBefore : 0L,
                    countRows(connection, "SellerProduct")
            );

            if (!hadExternalIdColumnBefore && sellerProductRowCountBefore > 0) {
                assertEquals(
                        Long.toString(readSellerProductId(connection, 1)),
                        readExternalSellerProductIdByRowId(connection, 1)
                );
            }
        }
    }

    private Connection openConnection(Path databaseFile) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
    }

    private void createLegacySellerProductTable(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE SellerProduct (
                        SellerProductId INTEGER NOT NULL,
                        SellerName TEXT NOT NULL,
                        ProductId INTEGER NOT NULL
                    )
                    """);
        }
    }

    private void insertLegacyRow(Connection connection, long sellerProductId, String sellerName, long productId)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "INSERT INTO SellerProduct (SellerProductId, SellerName, ProductId) VALUES ("
                            + sellerProductId + ", '"
                            + sellerName + "', "
                            + productId + ")"
            );
        }
    }

    private void insertSellerProduct(Connection connection, String sellerName, long productId, String externalId)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(
                    "INSERT INTO SellerProduct (SellerName, ProductId, ExternalSellerProductId) VALUES ('"
                            + sellerName + "', "
                            + productId + ", '"
                            + externalId + "')"
            );
        }
    }

    private boolean columnExists(Connection connection, String tableName, String columnName) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("PRAGMA table_info(" + tableName + ")")) {
            while (resultSet.next()) {
                if (columnName.equalsIgnoreCase(resultSet.getString("name"))) {
                    return true;
                }
            }
        }

        return false;
    }

    private boolean uniqueIndexExists(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("PRAGMA index_list(SellerProduct)")) {
            while (resultSet.next()) {
                if (!resultSet.getBoolean("unique")) {
                    continue;
                }

                String indexName = resultSet.getString("name");
                try (Statement indexStatement = connection.createStatement();
                     ResultSet indexInfo = indexStatement.executeQuery("PRAGMA index_info(" + indexName + ")")) {
                    boolean hasSellerName = false;
                    boolean hasExternalId = false;

                    while (indexInfo.next()) {
                        if ("SellerName".equalsIgnoreCase(indexInfo.getString("name"))) {
                            hasSellerName = true;
                        } else if ("ExternalSellerProductId".equalsIgnoreCase(indexInfo.getString("name"))) {
                            hasExternalId = true;
                        }
                    }

                    if (hasSellerName && hasExternalId) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private String readExternalSellerProductId(Connection connection, String sellerName) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT ExternalSellerProductId FROM SellerProduct WHERE SellerName = '" + sellerName + "'")) {
            if (!resultSet.next()) {
                throw new SQLException("Expected seller product row was not found.");
            }

            return resultSet.getString(1);
        }
    }

    private boolean reviewUniqueIndexExists(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("PRAGMA index_list(ProductMatchReview)")) {
            while (resultSet.next()) {
                if (!resultSet.getBoolean("unique")) {
                    continue;
                }

                String indexName = resultSet.getString("name");
                try (Statement indexStatement = connection.createStatement();
                     ResultSet indexInfo = indexStatement.executeQuery("PRAGMA index_info(" + indexName + ")")) {
                    boolean hasSellerName = false;
                    boolean hasExternalId = false;

                    while (indexInfo.next()) {
                        if ("SellerName".equalsIgnoreCase(indexInfo.getString("name"))) {
                            hasSellerName = true;
                        } else if ("ExternalSellerProductId".equalsIgnoreCase(indexInfo.getString("name"))) {
                            hasExternalId = true;
                        }
                    }

                    if (hasSellerName && hasExternalId) {
                        return true;
                    }
                }
            }
        }

        return false;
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

    private long readSellerProductId(Connection connection, long rowNumber) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT SellerProductId FROM SellerProduct ORDER BY SellerProductId LIMIT 1 OFFSET "
                             + (rowNumber - 1))) {
            if (!resultSet.next()) {
                throw new SQLException("Expected seller product row was not found.");
            }

            return resultSet.getLong(1);
        }
    }

    private String readExternalSellerProductIdByRowId(Connection connection, long rowNumber) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT ExternalSellerProductId FROM SellerProduct ORDER BY SellerProductId LIMIT 1 OFFSET "
                             + (rowNumber - 1))) {
            if (!resultSet.next()) {
                throw new SQLException("Expected seller product row was not found.");
            }

            return resultSet.getString(1);
        }
    }
}
