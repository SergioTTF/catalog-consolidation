package com.marketplace.catalog;

import com.marketplace.catalog.cli.ImportCatalogCommand;
import com.marketplace.catalog.application.CatalogImportService;
import com.marketplace.catalog.domain.MatcherSettings;
import com.marketplace.catalog.domain.ProductMatcher;
import com.marketplace.catalog.domain.ProductNormalizer;
import com.marketplace.catalog.persistence.SqliteCatalogRepository;
import com.marketplace.catalog.persistence.SchemaMigrator;
import com.marketplace.catalog.runtime.RuntimeMatchAdjudicatorFactory;

public final class CatalogConsolidationApplication {

    private CatalogConsolidationApplication() {
    }

    public static void main(String[] args) throws Exception {
        MatcherSettings matcherSettings = MatcherSettings.fromSystemProperties();
        CatalogImportService service = new CatalogImportService(
                new SqliteCatalogRepository(),
                new ProductMatcher(
                        new ProductNormalizer(),
                        matcherSettings,
                        RuntimeMatchAdjudicatorFactory.create(matcherSettings)
                ),
                new SchemaMigrator()
        );

        int exitCode = new ImportCatalogCommand(service).run(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }
}
