package com.marketplace.catalog.persistence;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.PreparedStatement;
import java.sql.Statement;

public final class SchemaMigrator {

    private static final String SELLER_PRODUCT_TABLE = "SellerProduct";
    private static final String SELLER_PRODUCT_UNIQUE_INDEX =
            "ux_seller_product_seller_name_external_seller_product_id";
    private static final String PRODUCT_MATCH_REVIEW_TABLE = "ProductMatchReview";
    private static final String PRODUCT_MATCH_REVIEW_UNIQUE_INDEX =
            "ux_product_match_review_seller_name_external_seller_product_id";

    public void migrate(Connection connection) throws SQLException {
        boolean restoreAutoCommit = connection.getAutoCommit();
        if (restoreAutoCommit) {
            connection.setAutoCommit(false);
        }

        try {
            if (!tableExists(connection, SELLER_PRODUCT_TABLE)) {
                createSellerProductTable(connection);
            } else if (!hasColumn(connection, SELLER_PRODUCT_TABLE, "ExternalSellerProductId")) {
                rebuildSellerProductTable(connection);
            }

            ensureUniqueIndex(connection);
            ensureProductMatchReviewTable(connection);
            ensureProductMatchReviewColumns(connection);
            ensureProductMatchReviewUniqueIndex(connection);

            if (restoreAutoCommit) {
                connection.commit();
            }
        } catch (SQLException exception) {
            if (restoreAutoCommit) {
                connection.rollback();
            }

            throw exception;
        } finally {
            if (restoreAutoCommit) {
                connection.setAutoCommit(true);
            }
        }
    }

    private void createSellerProductTable(Connection connection) throws SQLException {
        String sql = """
                CREATE TABLE SellerProduct (
                    SellerProductId INTEGER PRIMARY KEY AUTOINCREMENT,
                    SellerName TEXT NOT NULL,
                    ProductId INTEGER NOT NULL,
                    ExternalSellerProductId TEXT NOT NULL
                )
                """;

        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private void rebuildSellerProductTable(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE SellerProduct RENAME TO SellerProduct_legacy");
            statement.executeUpdate("""
                    CREATE TABLE SellerProduct (
                        SellerProductId INTEGER PRIMARY KEY AUTOINCREMENT,
                        SellerName TEXT NOT NULL,
                        ProductId INTEGER NOT NULL,
                        ExternalSellerProductId TEXT NOT NULL
                    )
                    """);
            statement.executeUpdate("""
                    INSERT INTO SellerProduct (
                        SellerProductId,
                        SellerName,
                        ProductId,
                        ExternalSellerProductId
                    )
                    SELECT
                        SellerProductId,
                        SellerName,
                        ProductId,
                        CAST(SellerProductId AS TEXT)
                    FROM SellerProduct_legacy
                    """);
            statement.executeUpdate("DROP TABLE SellerProduct_legacy");
        }
    }

    private void ensureUniqueIndex(Connection connection) throws SQLException {
        if (hasUniqueIndex(connection, SELLER_PRODUCT_TABLE)) {
            return;
        }

        String sql = """
                CREATE UNIQUE INDEX IF NOT EXISTS ux_seller_product_seller_name_external_seller_product_id
                ON SellerProduct (SellerName, ExternalSellerProductId)
                """;

        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private void ensureProductMatchReviewTable(Connection connection) throws SQLException {
        if (tableExists(connection, PRODUCT_MATCH_REVIEW_TABLE)) {
            return;
        }

        String sql = """
                CREATE TABLE ProductMatchReview (
                    ProductMatchReviewId INTEGER PRIMARY KEY AUTOINCREMENT,
                    SellerName TEXT NOT NULL,
                    ExternalSellerProductId TEXT NOT NULL,
                    IncomingProductJson TEXT NOT NULL,
                    TopCandidateProductIdsJson TEXT NOT NULL,
                    ConfidenceScore REAL NOT NULL,
                    DecisionReasonsJson TEXT NOT NULL,
                    Status TEXT NOT NULL DEFAULT 'PENDING',
                    ResolvedProductId INTEGER,
                    ResolvedAtUtc TEXT
                )
                """;

        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private void ensureProductMatchReviewUniqueIndex(Connection connection) throws SQLException {
        if (hasUniqueIndex(connection, PRODUCT_MATCH_REVIEW_TABLE)) {
            return;
        }

        String sql = """
                CREATE UNIQUE INDEX IF NOT EXISTS ux_product_match_review_seller_name_external_seller_product_id
                ON ProductMatchReview (SellerName, ExternalSellerProductId)
                """;

        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private void ensureProductMatchReviewColumns(Connection connection) throws SQLException {
        if (!hasColumn(connection, PRODUCT_MATCH_REVIEW_TABLE, "Status")) {
            addColumn(connection, "ALTER TABLE ProductMatchReview ADD COLUMN Status TEXT NOT NULL DEFAULT 'PENDING'");
        }

        if (!hasColumn(connection, PRODUCT_MATCH_REVIEW_TABLE, "ResolvedAtUtc")) {
            addColumn(connection, "ALTER TABLE ProductMatchReview ADD COLUMN ResolvedAtUtc TEXT");
        }

        if (!hasColumn(connection, PRODUCT_MATCH_REVIEW_TABLE, "ResolvedProductId")) {
            addColumn(connection, "ALTER TABLE ProductMatchReview ADD COLUMN ResolvedProductId INTEGER");
        }

        if (!hasColumn(connection, PRODUCT_MATCH_REVIEW_TABLE, "ReviewOutcome")) {
            addColumn(connection, "ALTER TABLE ProductMatchReview ADD COLUMN ReviewOutcome TEXT");
        }
    }

    private boolean tableExists(Connection connection, String tableName) throws SQLException {
        String sql = """
                SELECT 1
                FROM sqlite_master
                WHERE type = 'table'
                  AND name = ?
                LIMIT 1
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, tableName);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    private boolean hasColumn(Connection connection, String tableName, String columnName) throws SQLException {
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

    private boolean hasUniqueIndex(Connection connection, String tableName) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet indexList = statement.executeQuery("PRAGMA index_list(" + tableName + ")")) {
            while (indexList.next()) {
                if (!indexList.getBoolean("unique")) {
                    continue;
                }

                String indexName = indexList.getString("name");
                try (Statement indexInfoStatement = connection.createStatement();
                     ResultSet indexInfo = indexInfoStatement.executeQuery("PRAGMA index_info(" + indexName + ")")) {
                    boolean hasSellerName = false;
                    boolean hasExternalId = false;

                    while (indexInfo.next()) {
                        String columnName = indexInfo.getString("name");
                        if ("SellerName".equalsIgnoreCase(columnName)) {
                            hasSellerName = true;
                        } else if ("ExternalSellerProductId".equalsIgnoreCase(columnName)) {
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

    private void addColumn(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }
}
