package com.marketplace.catalog.persistence;

import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;
import com.marketplace.catalog.model.ProductMatchReview;
import com.marketplace.catalog.model.ProductMatchReviewStatus;
import com.marketplace.catalog.model.SellerProductLink;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface CatalogRepository {

    List<CatalogProduct> loadProducts(Connection connection) throws SQLException;

    Optional<CatalogProduct> loadProductById(Connection connection, long productId) throws SQLException;

    CatalogProduct insertProduct(Connection connection, IncomingProduct incomingProduct) throws SQLException;

    void insertSellerLink(Connection connection, SellerProductLink sellerProductLink) throws SQLException;

    boolean sellerLinkExists(Connection connection, String sellerName, String externalSellerProductId) throws SQLException;

    void createPendingProductMatchReview(Connection connection, ProductMatchReview review) throws SQLException;

    void updatePendingProductMatchReview(Connection connection, ProductMatchReview review) throws SQLException;

    List<ProductMatchReview> loadPendingProductMatchReviews(Connection connection) throws SQLException;

    void resolvePendingProductMatchReview(Connection connection, String sellerName, String externalSellerProductId)
            throws SQLException;

    Optional<ProductMatchReview> findProductMatchReview(
            Connection connection,
            String sellerName,
            String externalSellerProductId
    ) throws SQLException;

    void resolveProductMatchReview(
            Connection connection,
            String sellerName,
            String externalSellerProductId,
            ProductMatchReviewStatus status,
            long resolvedProductId
    ) throws SQLException;

    default void upsertProductMatchReview(Connection connection, ProductMatchReview review) throws SQLException {
        createPendingProductMatchReview(connection, review);
    }
}
