package com.marketplace.catalog.persistence;

import com.marketplace.catalog.domain.MatchReason;
import com.marketplace.catalog.model.IncomingProduct;
import com.marketplace.catalog.model.ProductMatchReview;
import com.marketplace.catalog.model.ProductMatchReviewStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteCatalogRepositoryTest {

    private final SchemaMigrator schemaMigrator = new SchemaMigrator();
    private final SqliteCatalogRepository repository = new SqliteCatalogRepository();

    @TempDir
    Path tempDir;

    @Test
    void upsertsPendingReviewsAndResolvesTheStoredCase() throws SQLException {
        Path databaseFile = tempDir.resolve("reviews.db");

        try (Connection connection = openConnection(databaseFile)) {
            schemaMigrator.migrate(connection);

            repository.createPendingProductMatchReview(
                    connection,
                    ProductMatchReview.pending(
                            "MegaStore",
                            "seller-1",
                            new IncomingProduct("seller-1", "MegaStore", "Galaxy Smartphone S23", "Samsung", "Electronics"),
                            List.of(10L, 20L),
                            0.60,
                            List.of(MatchReason.SHARED_BRAND, MatchReason.SHARED_CATEGORY)
                    )
            );

            assertEquals(1, repository.loadPendingProductMatchReviews(connection).size());

            repository.updatePendingProductMatchReview(
                    connection,
                    ProductMatchReview.pending(
                            "MegaStore",
                            "seller-1",
                            new IncomingProduct("seller-1", "MegaStore", "Galaxy Smartphone S23 Ultra", "Samsung", "Electronics"),
                            List.of(10L, 20L),
                            0.64,
                            List.of(MatchReason.SHARED_BRAND, MatchReason.SHARED_CATEGORY, MatchReason.HEURISTIC_REVIEW_REQUIRED)
                    )
            );

            List<ProductMatchReview> pendingReviews = repository.loadPendingProductMatchReviews(connection);
            assertEquals(1, pendingReviews.size());
            assertEquals("Galaxy Smartphone S23 Ultra", pendingReviews.get(0).incomingProduct().name());
            assertEquals(0.64, pendingReviews.get(0).confidenceScore());

            repository.resolveProductMatchReview(
                    connection,
                    "MegaStore",
                    "seller-1",
                    ProductMatchReviewStatus.APPROVED_MATCH,
                    10L
            );

            assertTrue(repository.loadPendingProductMatchReviews(connection).isEmpty());
            assertEquals("APPROVED_MATCH", readStatus(connection, "MegaStore", "seller-1"));
            assertEquals(10L, readResolvedProductId(connection, "MegaStore", "seller-1"));
            assertTrue(readResolvedAtUtc(connection, "MegaStore", "seller-1") != null);
            assertEquals("MATCH_ACCEPTED", readReviewOutcome(connection, "MegaStore", "seller-1"));
        }
    }

    @Test
    void resolvingPendingReviewsDoesNotStoreAFakeResolvedProductId() throws SQLException {
        Path databaseFile = tempDir.resolve("resolved-reviews.db");

        try (Connection connection = openConnection(databaseFile)) {
            schemaMigrator.migrate(connection);

            repository.createPendingProductMatchReview(
                    connection,
                    ProductMatchReview.pending(
                            "MegaStore",
                            "seller-2",
                            new IncomingProduct("seller-2", "MegaStore", "Galaxy Smartphone S23 Ultra", "Samsung", "Electronics"),
                            List.of(10L, 20L),
                            0.64,
                            List.of(MatchReason.SHARED_BRAND, MatchReason.SHARED_CATEGORY)
                    )
            );

            repository.resolvePendingProductMatchReview(connection, "MegaStore", "seller-2");

            assertTrue(repository.loadPendingProductMatchReviews(connection).isEmpty());

            ProductMatchReview review = repository.findProductMatchReview(connection, "MegaStore", "seller-2").orElseThrow();
            assertEquals(ProductMatchReviewStatus.RESOLVED, review.status());
            assertNull(review.resolvedProductId());
            assertTrue(review.resolvedAtUtc() != null);
            assertNull(review.reviewOutcome());
        }
    }

    private Connection openConnection(Path databaseFile) throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + databaseFile.toAbsolutePath());
    }

    private String readStatus(Connection connection, String sellerName, String externalSellerProductId)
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

    private String readResolvedAtUtc(Connection connection, String sellerName, String externalSellerProductId)
            throws SQLException {
        String sql = """
                SELECT ResolvedAtUtc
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

    private String readReviewOutcome(Connection connection, String sellerName, String externalSellerProductId)
            throws SQLException {
        String sql = """
                SELECT ReviewOutcome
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
}
