package com.marketplace.catalog.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.marketplace.catalog.domain.MatchReason;
import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;
import com.marketplace.catalog.model.ProductMatchReview;
import com.marketplace.catalog.model.ProductMatchReviewStatus;
import com.marketplace.catalog.model.SellerProductLink;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class SqliteCatalogRepository implements CatalogRepository {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final String PENDING_REVIEW_STATUS = "PENDING";

    @Override
    public List<CatalogProduct> loadProducts(Connection connection) throws SQLException {
        String sql = "SELECT Id, Name, Brand, Category FROM Product ORDER BY Id";
        List<CatalogProduct> products = new ArrayList<>();

        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            while (resultSet.next()) {
                products.add(new CatalogProduct(
                        resultSet.getLong("Id"),
                        resultSet.getString("Name"),
                        resultSet.getString("Brand"),
                        resultSet.getString("Category")
                ));
            }
        }

        return products;
    }

    @Override
    public Optional<CatalogProduct> loadProductById(Connection connection, long productId) throws SQLException {
        String sql = "SELECT Id, Name, Brand, Category FROM Product WHERE Id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, productId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }

                return Optional.of(new CatalogProduct(
                        resultSet.getLong("Id"),
                        resultSet.getString("Name"),
                        resultSet.getString("Brand"),
                        resultSet.getString("Category")
                ));
            }
        }
    }

    @Override
    public CatalogProduct insertProduct(Connection connection, IncomingProduct incomingProduct) throws SQLException {
        String sql = "INSERT INTO Product (Name, Brand, Category) VALUES (?, ?, ?)";

        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, incomingProduct.name());
            statement.setString(2, incomingProduct.brand());
            statement.setString(3, incomingProduct.category());
            statement.executeUpdate();

            try (ResultSet generatedKeys = statement.getGeneratedKeys()) {
                if (!generatedKeys.next()) {
                    throw new SQLException("Failed to retrieve generated product id.");
                }

                return new CatalogProduct(
                        generatedKeys.getLong(1),
                        incomingProduct.name(),
                        incomingProduct.brand(),
                        incomingProduct.category()
                );
            }
        }
    }

    @Override
    public void insertSellerLink(Connection connection, SellerProductLink sellerProductLink) throws SQLException {
        String sql = """
                INSERT INTO SellerProduct (SellerName, ProductId, ExternalSellerProductId)
                VALUES (?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sellerProductLink.sellerName());
            statement.setLong(2, sellerProductLink.productId());
            statement.setString(3, sellerProductLink.externalSellerProductId());
            statement.executeUpdate();
        }
    }

    @Override
    public boolean sellerLinkExists(Connection connection, String sellerName, String externalSellerProductId)
            throws SQLException {
        String sql = """
                SELECT 1
                FROM SellerProduct
                WHERE SellerName = ?
                  AND ExternalSellerProductId = ?
                LIMIT 1
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sellerName);
            statement.setString(2, externalSellerProductId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    @Override
    public void createPendingProductMatchReview(Connection connection, ProductMatchReview review) throws SQLException {
        upsertPendingProductMatchReview(connection, review);
    }

    @Override
    public void updatePendingProductMatchReview(Connection connection, ProductMatchReview review) throws SQLException {
        upsertPendingProductMatchReview(connection, review);
    }

    @Override
    public List<ProductMatchReview> loadPendingProductMatchReviews(Connection connection) throws SQLException {
        String sql = """
                SELECT SellerName, ExternalSellerProductId, IncomingProductJson, TopCandidateProductIdsJson,
                       ConfidenceScore, DecisionReasonsJson, Status, ResolvedProductId, ResolvedAtUtc, ReviewOutcome
                FROM ProductMatchReview
                WHERE Status = ?
                ORDER BY ProductMatchReviewId
                """;

        List<ProductMatchReview> reviews = new ArrayList<>();

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, PENDING_REVIEW_STATUS);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    reviews.add(readReview(resultSet));
                }
            }
        }

        return reviews;
    }

    @Override
    public Optional<ProductMatchReview> findProductMatchReview(
            Connection connection,
            String sellerName,
            String externalSellerProductId
    ) throws SQLException {
        String sql = """
                SELECT SellerName, ExternalSellerProductId, IncomingProductJson, TopCandidateProductIdsJson,
                       ConfidenceScore, DecisionReasonsJson, Status, ResolvedProductId, ResolvedAtUtc, ReviewOutcome
                FROM ProductMatchReview
                WHERE SellerName = ?
                  AND ExternalSellerProductId = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sellerName);
            statement.setString(2, externalSellerProductId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return Optional.empty();
                }

                return Optional.of(readReview(resultSet));
            }
        }
    }

    @Override
    public void resolvePendingProductMatchReview(Connection connection, String sellerName, String externalSellerProductId)
            throws SQLException {
        String sql = """
                UPDATE ProductMatchReview
                SET Status = ?,
                    ResolvedProductId = NULL,
                    ResolvedAtUtc = CURRENT_TIMESTAMP,
                    ReviewOutcome = NULL
                WHERE SellerName = ?
                  AND ExternalSellerProductId = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, ProductMatchReviewStatus.RESOLVED.name());
            statement.setString(2, sellerName);
            statement.setString(3, externalSellerProductId);
            statement.executeUpdate();
        }
    }

    @Override
    public void resolveProductMatchReview(
            Connection connection,
            String sellerName,
            String externalSellerProductId,
            ProductMatchReviewStatus status,
            long resolvedProductId
    ) throws SQLException {
        String sql = """
                UPDATE ProductMatchReview
                SET Status = ?,
                    ResolvedProductId = ?,
                    ResolvedAtUtc = CURRENT_TIMESTAMP,
                    ReviewOutcome = ?
                WHERE SellerName = ?
                  AND ExternalSellerProductId = ?
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setLong(2, resolvedProductId);
            statement.setString(3, reviewOutcomeForStatus(status));
            statement.setString(4, sellerName);
            statement.setString(5, externalSellerProductId);
            statement.executeUpdate();
        }
    }

    private void upsertPendingProductMatchReview(Connection connection, ProductMatchReview review) throws SQLException {
        String sql = """
                INSERT INTO ProductMatchReview (
                    SellerName,
                    ExternalSellerProductId,
                    IncomingProductJson,
                    TopCandidateProductIdsJson,
                    ConfidenceScore,
                    DecisionReasonsJson,
                    Status,
                    ResolvedProductId,
                    ResolvedAtUtc,
                    ReviewOutcome
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(SellerName, ExternalSellerProductId) DO UPDATE SET
                    IncomingProductJson = excluded.IncomingProductJson,
                    TopCandidateProductIdsJson = excluded.TopCandidateProductIdsJson,
                    ConfidenceScore = excluded.ConfidenceScore,
                    DecisionReasonsJson = excluded.DecisionReasonsJson,
                    Status = 'PENDING',
                    ResolvedProductId = NULL,
                    ResolvedAtUtc = NULL,
                    ReviewOutcome = NULL
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, review.sellerName());
            statement.setString(2, review.externalSellerProductId());
            statement.setString(3, toJson(review.incomingProduct()));
            statement.setString(4, toJson(review.topCandidateProductIds()));
            statement.setDouble(5, review.confidenceScore());
            statement.setString(6, toJson(review.reasons()));
            statement.setString(7, PENDING_REVIEW_STATUS);
            statement.setNull(8, java.sql.Types.INTEGER);
            statement.setNull(9, java.sql.Types.VARCHAR);
            statement.setNull(10, java.sql.Types.VARCHAR);
            statement.executeUpdate();
        }
    }

    private ProductMatchReview readReview(ResultSet resultSet) throws SQLException {
        String status = resultSet.getString("Status");
        long resolvedProductIdValue = resultSet.getLong("ResolvedProductId");
        Long resolvedProductId = resultSet.wasNull() ? null : resolvedProductIdValue;
        return new ProductMatchReview(
                resultSet.getString("SellerName"),
                resultSet.getString("ExternalSellerProductId"),
                fromJson(resultSet.getString("IncomingProductJson"), IncomingProduct.class),
                fromJson(resultSet.getString("TopCandidateProductIdsJson"), new TypeReference<List<Long>>() {
                }),
                resultSet.getDouble("ConfidenceScore"),
                fromJson(resultSet.getString("DecisionReasonsJson"), new TypeReference<List<MatchReason>>() {
                }),
                ProductMatchReviewStatus.valueOf(status),
                resolvedProductId,
                resultSet.getString("ResolvedAtUtc"),
                fromNullableOutcome(resultSet.getString("ReviewOutcome"))
        );
    }

    private String toJson(Object value) throws SQLException {
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new SQLException("Failed to serialize product match review payload.", exception);
        }
    }

    private <T> T fromJson(String json, Class<T> valueType) throws SQLException {
        try {
            return OBJECT_MAPPER.readValue(json, valueType);
        } catch (Exception exception) {
            throw new SQLException("Failed to deserialize product match review payload.", exception);
        }
    }

    private <T> T fromJson(String json, TypeReference<T> valueType) throws SQLException {
        try {
            return OBJECT_MAPPER.readValue(json, valueType);
        } catch (Exception exception) {
            throw new SQLException("Failed to deserialize product match review payload.", exception);
        }
    }

    private String reviewOutcomeForStatus(ProductMatchReviewStatus status) {
        if (status == ProductMatchReviewStatus.APPROVED_MATCH) {
            return "MATCH_ACCEPTED";
        }

        if (status == ProductMatchReviewStatus.APPROVED_NEW_PRODUCT) {
            return "MATCH_REJECTED";
        }

        return null;
    }

    private com.marketplace.catalog.model.ProductMatchReviewOutcome fromNullableOutcome(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }

        return com.marketplace.catalog.model.ProductMatchReviewOutcome.valueOf(value);
    }
}
