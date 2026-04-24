package com.marketplace.catalog.application;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.marketplace.catalog.domain.MatchDecision;
import com.marketplace.catalog.domain.MatchDecisionType;
import com.marketplace.catalog.domain.MatchField;
import com.marketplace.catalog.domain.NormalizedProductKey;
import com.marketplace.catalog.domain.ProductMatcher;
import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;
import com.marketplace.catalog.model.ProductMatchReview;
import com.marketplace.catalog.model.ProductMatchReviewStatus;
import com.marketplace.catalog.model.SellerProductLink;
import com.marketplace.catalog.persistence.CatalogRepository;
import com.marketplace.catalog.persistence.SchemaMigrator;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class CatalogImportService {

    private final CatalogRepository catalogRepository;
    private final ProductMatcher productMatcher;
    private final SchemaMigrator schemaMigrator;
    private final ObjectMapper objectMapper;

    public CatalogImportService(
            CatalogRepository catalogRepository,
            ProductMatcher productMatcher,
            SchemaMigrator schemaMigrator
    ) {
        this.catalogRepository = catalogRepository;
        this.productMatcher = productMatcher;
        this.schemaMigrator = schemaMigrator;
        this.objectMapper = new ObjectMapper();
    }

    public ImportReport importCatalog(Path databasePath, Path inputPath) throws IOException, SQLException {
        return importCatalog(databasePath, inputPath, MatchField.defaultSelection());
    }

    public ImportReport importCatalog(Path databasePath, Path inputPath, Set<MatchField> matchFields)
            throws IOException, SQLException {
        List<IncomingProduct> incomingProducts = readInput(inputPath);
        String jdbcUrl = "jdbc:sqlite:" + databasePath.toAbsolutePath();
        Set<MatchField> normalizedMatchFields = MatchField.immutableCopy(matchFields);

        try (Connection connection = DriverManager.getConnection(jdbcUrl)) {
            boolean restoreAutoCommit = connection.getAutoCommit();
            if (restoreAutoCommit) {
                connection.setAutoCommit(false);
            }

            try {
                schemaMigrator.migrate(connection);
                ImportResult result = importRows(connection, incomingProducts, normalizedMatchFields);
                int pendingReviewRows = catalogRepository.loadPendingProductMatchReviews(connection).size();
                List<String> notes = new ArrayList<>(result.notes());
                if (pendingReviewRows > 0) {
                    notes.add("Pending manual review workload: " + pendingReviewRows + " row(s).");
                }
                connection.commit();

                return new ImportReport(
                        "SUCCESS",
                        incomingProducts.size(),
                        result.insertedProducts(),
                        result.matchedProducts(),
                        result.reviewQueuedRows(),
                        result.skippedRows(),
                        result.createdSellerLinks(),
                        pendingReviewRows,
                        notes
                );
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                if (restoreAutoCommit) {
                    connection.setAutoCommit(true);
                }
            }
        }
    }

    public List<IncomingProduct> readInput(Path inputPath) throws IOException {
        return objectMapper.readValue(inputPath.toFile(), new TypeReference<>() {
        });
    }

    public CatalogRepository catalogRepository() {
        return catalogRepository;
    }

    public List<ProductMatchReview> loadPendingProductMatchReviews(Path databasePath) throws SQLException {
        String jdbcUrl = "jdbc:sqlite:" + databasePath.toAbsolutePath();

        try (Connection connection = DriverManager.getConnection(jdbcUrl)) {
            boolean restoreAutoCommit = connection.getAutoCommit();
            if (restoreAutoCommit) {
                connection.setAutoCommit(false);
            }

            try {
                schemaMigrator.migrate(connection);
                List<ProductMatchReview> reviews = catalogRepository.loadPendingProductMatchReviews(connection);
                connection.commit();
                return reviews;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                if (restoreAutoCommit) {
                    connection.setAutoCommit(true);
                }
            }
        }
    }

    public ProductMatcher productMatcher() {
        return productMatcher;
    }

    public SchemaMigrator schemaMigrator() {
        return schemaMigrator;
    }

    public CatalogProduct approveMatch(Path databasePath, String sellerName, String externalSellerProductId, long productId)
            throws IOException, SQLException {
        String jdbcUrl = "jdbc:sqlite:" + databasePath.toAbsolutePath();

        try (Connection connection = DriverManager.getConnection(jdbcUrl)) {
            boolean restoreAutoCommit = connection.getAutoCommit();
            if (restoreAutoCommit) {
                connection.setAutoCommit(false);
            }

            try {
                schemaMigrator.migrate(connection);
                ProductMatchReview review = catalogRepository.findProductMatchReview(connection, sellerName, externalSellerProductId)
                        .orElseThrow(() -> new IllegalArgumentException("No review found for seller product " + sellerName + "/" + externalSellerProductId));
                if (review.status().isApproved() && review.resolvedProductId() != null && review.resolvedProductId() > 0L) {
                    CatalogProduct resolvedProduct = catalogRepository.loadProductById(connection, review.resolvedProductId())
                            .orElseThrow(() -> new SQLException("Resolved product no longer exists: " + review.resolvedProductId()));
                    if (review.reviewOutcome() == null) {
                        catalogRepository.resolveProductMatchReview(
                                connection,
                                sellerName,
                                externalSellerProductId,
                                review.status(),
                                resolvedProduct.id()
                        );
                    }
                    if (!catalogRepository.sellerLinkExists(connection, sellerName, externalSellerProductId)) {
                        catalogRepository.insertSellerLink(
                                connection,
                                new SellerProductLink(sellerName, resolvedProduct.id(), externalSellerProductId)
                        );
                    }
                    connection.commit();
                    return resolvedProduct;
                }

                CatalogProduct resolvedProduct = catalogRepository.loadProductById(connection, productId)
                        .orElseThrow(() -> new IllegalArgumentException("No product found with id " + productId));
                catalogRepository.resolveProductMatchReview(
                        connection,
                        sellerName,
                        externalSellerProductId,
                        ProductMatchReviewStatus.APPROVED_MATCH,
                        resolvedProduct.id()
                );
                if (!catalogRepository.sellerLinkExists(connection, sellerName, externalSellerProductId)) {
                    catalogRepository.insertSellerLink(
                            connection,
                            new SellerProductLink(sellerName, resolvedProduct.id(), externalSellerProductId)
                    );
                }
                connection.commit();
                return resolvedProduct;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                if (restoreAutoCommit) {
                    connection.setAutoCommit(true);
                }
            }
        }
    }

    public CatalogProduct approveNewProduct(Path databasePath, String sellerName, String externalSellerProductId)
            throws IOException, SQLException {
        String jdbcUrl = "jdbc:sqlite:" + databasePath.toAbsolutePath();

        try (Connection connection = DriverManager.getConnection(jdbcUrl)) {
            boolean restoreAutoCommit = connection.getAutoCommit();
            if (restoreAutoCommit) {
                connection.setAutoCommit(false);
            }

            try {
                schemaMigrator.migrate(connection);
                ProductMatchReview review = catalogRepository.findProductMatchReview(connection, sellerName, externalSellerProductId)
                        .orElseThrow(() -> new IllegalArgumentException("No review found for seller product " + sellerName + "/" + externalSellerProductId));

                if (review.status().isApproved()
                        && review.resolvedProductId() != null
                        && review.resolvedProductId() > 0L) {
                    CatalogProduct resolvedProduct = catalogRepository.loadProductById(connection, review.resolvedProductId())
                            .orElseThrow(() -> new SQLException("Resolved product no longer exists: " + review.resolvedProductId()));
                    if (review.reviewOutcome() == null) {
                        catalogRepository.resolveProductMatchReview(
                                connection,
                                sellerName,
                                externalSellerProductId,
                                review.status(),
                                resolvedProduct.id()
                        );
                    }
                    if (!catalogRepository.sellerLinkExists(connection, sellerName, externalSellerProductId)) {
                        catalogRepository.insertSellerLink(
                                connection,
                                new SellerProductLink(sellerName, resolvedProduct.id(), externalSellerProductId)
                        );
                    }
                    connection.commit();
                    return resolvedProduct;
                }

                CatalogProduct resolvedProduct = catalogRepository.insertProduct(connection, review.incomingProduct());
                catalogRepository.resolveProductMatchReview(
                        connection,
                        sellerName,
                        externalSellerProductId,
                        ProductMatchReviewStatus.APPROVED_NEW_PRODUCT,
                        resolvedProduct.id()
                );
                if (!catalogRepository.sellerLinkExists(connection, sellerName, externalSellerProductId)) {
                    catalogRepository.insertSellerLink(
                            connection,
                            new SellerProductLink(sellerName, resolvedProduct.id(), externalSellerProductId)
                    );
                }
                connection.commit();
                return resolvedProduct;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            } finally {
                if (restoreAutoCommit) {
                    connection.setAutoCommit(true);
                }
            }
        }
    }

    private ImportResult importRows(
            Connection connection,
            List<IncomingProduct> incomingProducts,
            Set<MatchField> matchFields
    ) throws SQLException {
        List<CatalogProduct> catalogProducts = catalogRepository.loadProducts(connection);
        Map<NormalizedProductKey, CatalogProduct> index = new HashMap<>(productMatcher.indexByNormalizedKey(catalogProducts, matchFields));
        int insertedProducts = 0;
        int matchedProducts = 0;
        int reviewQueuedRows = 0;
        int createdSellerLinks = 0;
        int skippedRows = 0;
        int skippedDuplicateLinks = 0;
        List<String> notes = new ArrayList<>();

        for (int rowIndex = 0; rowIndex < incomingProducts.size(); rowIndex++) {
            IncomingProduct incomingProduct = incomingProducts.get(rowIndex);
            int rowNumber = rowIndex + 1;
            Optional<String> validationError = validateIncomingProduct(incomingProduct);
            if (validationError.isPresent()) {
                skippedRows++;
                notes.add("Row " + rowNumber + " skipped: " + validationError.get());
                continue;
            }

            Optional<ProductMatchReview> existingReview = catalogRepository.findProductMatchReview(
                    connection,
                    incomingProduct.sellerName(),
                    incomingProduct.id()
            );

            if (existingReview.isPresent()) {
                ProductMatchReview review = existingReview.get();
                if (review.status().isApproved()) {
                    CatalogProduct resolvedProduct = applyApprovedReview(
                            connection,
                            review,
                            catalogProducts,
                            index,
                            matchFields
                    );
                    if (resolvedProduct == null) {
                        skippedRows++;
                        notes.add("Row " + rowNumber + " skipped: approved review could not be applied.");
                        continue;
                    }

                    if (catalogRepository.sellerLinkExists(connection, incomingProduct.sellerName(), incomingProduct.id())) {
                        skippedRows++;
                        skippedDuplicateLinks++;
                        continue;
                    }

                    catalogRepository.insertSellerLink(
                            connection,
                            new SellerProductLink(incomingProduct.sellerName(), resolvedProduct.id(), incomingProduct.id())
                    );
                    createdSellerLinks++;
                    matchedProducts++;
                    continue;
                }

                continue;
            }

            MatchDecision decision = productMatcher.decideMatch(incomingProduct, index, catalogProducts, matchFields);
            CatalogProduct resolvedProduct = null;

            if (decision.type() == MatchDecisionType.AUTO_MATCH) {
                matchedProducts++;
                resolvedProduct = decision.matchedProduct();
            } else if (decision.type() == MatchDecisionType.REVIEW_REQUIRED) {
                catalogRepository.upsertProductMatchReview(
                        connection,
                        ProductMatchReview.pending(
                                incomingProduct.sellerName(),
                                incomingProduct.id(),
                                incomingProduct,
                                decision.candidateProductIds(),
                                decision.confidence(),
                                decision.reasons()
                        )
                );
                reviewQueuedRows++;
                notes.add("Row " + rowNumber + " queued for manual review.");
            } else {
                resolvedProduct = catalogRepository.insertProduct(connection, incomingProduct);
                index.put(productMatcher.normalizedKey(resolvedProduct, matchFields), resolvedProduct);
                catalogProducts.add(resolvedProduct);
                insertedProducts++;
            }

            if (resolvedProduct == null) {
                continue;
            }

            if (catalogRepository.sellerLinkExists(connection, incomingProduct.sellerName(), incomingProduct.id())) {
                skippedRows++;
                skippedDuplicateLinks++;
                continue;
            }

            catalogRepository.insertSellerLink(
                    connection,
                    new SellerProductLink(incomingProduct.sellerName(), resolvedProduct.id(), incomingProduct.id())
            );
            createdSellerLinks++;
        }

        if (skippedDuplicateLinks > 0) {
            notes.add("Skipped " + skippedDuplicateLinks + " duplicate seller link(s).");
        }

        return new ImportResult(insertedProducts, matchedProducts, reviewQueuedRows, skippedRows, createdSellerLinks, notes);
    }

    private CatalogProduct applyApprovedReview(
            Connection connection,
            ProductMatchReview review,
            List<CatalogProduct> catalogProducts,
            Map<NormalizedProductKey, CatalogProduct> index,
            Set<MatchField> matchFields
    ) throws SQLException {
        if (review.resolvedProductId() == null || review.resolvedProductId() <= 0L) {
            if (review.status() == ProductMatchReviewStatus.APPROVED_NEW_PRODUCT) {
                CatalogProduct resolvedProduct = catalogRepository.insertProduct(connection, review.incomingProduct());
                catalogRepository.resolveProductMatchReview(
                        connection,
                        review.sellerName(),
                        review.externalSellerProductId(),
                        ProductMatchReviewStatus.APPROVED_NEW_PRODUCT,
                        resolvedProduct.id()
                );
                catalogProducts.add(resolvedProduct);
                index.put(productMatcher.normalizedKey(resolvedProduct, matchFields), resolvedProduct);
                return resolvedProduct;
            }

            if (!review.topCandidateProductIds().isEmpty()) {
                long resolvedProductId = review.topCandidateProductIds().get(0);
                CatalogProduct inferredProduct = catalogRepository.loadProductById(connection, resolvedProductId)
                        .orElseThrow(() -> new SQLException("Approved match review references a missing product id."));
                catalogRepository.resolveProductMatchReview(
                        connection,
                        review.sellerName(),
                        review.externalSellerProductId(),
                        ProductMatchReviewStatus.APPROVED_MATCH,
                        inferredProduct.id()
                );
                return inferredProduct;
            }

            throw new SQLException("Approved match review is missing a resolved product id.");
        }

        CatalogProduct resolvedProduct = catalogRepository.loadProductById(connection, review.resolvedProductId())
                .orElse(null);
        if (resolvedProduct == null) {
            if (review.status() == ProductMatchReviewStatus.APPROVED_NEW_PRODUCT) {
                CatalogProduct createdProduct = catalogRepository.insertProduct(connection, review.incomingProduct());
                catalogRepository.resolveProductMatchReview(
                        connection,
                        review.sellerName(),
                        review.externalSellerProductId(),
                        ProductMatchReviewStatus.APPROVED_NEW_PRODUCT,
                        createdProduct.id()
                );
                catalogProducts.add(createdProduct);
                index.put(productMatcher.normalizedKey(createdProduct, matchFields), createdProduct);
                return createdProduct;
            }

            return null;
        }

        if (review.reviewOutcome() == null) {
            catalogRepository.resolveProductMatchReview(
                    connection,
                    review.sellerName(),
                    review.externalSellerProductId(),
                    review.status(),
                    resolvedProduct.id()
            );
        }

        if (review.status() == ProductMatchReviewStatus.APPROVED_NEW_PRODUCT) {
            index.put(productMatcher.normalizedKey(resolvedProduct, matchFields), resolvedProduct);
            if (catalogProducts.stream().noneMatch(product -> product.id() == resolvedProduct.id())) {
                catalogProducts.add(resolvedProduct);
            }
        }

        return resolvedProduct;
    }

    private Optional<String> validateIncomingProduct(IncomingProduct incomingProduct) {
        List<String> validationErrors = new ArrayList<>();

        if (isBlank(incomingProduct.sellerName())) {
            validationErrors.add("seller name is required");
        }
        if (isBlank(incomingProduct.id())) {
            validationErrors.add("external seller product id is required");
        }
        if (isBlank(incomingProduct.name())) {
            validationErrors.add("product name is required");
        }

        if (validationErrors.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(String.join(", ", validationErrors));
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private record ImportResult(
            int insertedProducts,
            int matchedProducts,
            int reviewQueuedRows,
            int skippedRows,
            int createdSellerLinks,
            List<String> notes
    ) {
    }
}
