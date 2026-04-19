package com.marketplace.catalog.runtime;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.marketplace.catalog.domain.MatchAdjudicator;
import com.marketplace.catalog.domain.MatcherSettings;
import com.marketplace.catalog.domain.NoopMatchAdjudicator;

import java.net.http.HttpClient;

public final class RuntimeMatchAdjudicatorFactory {

    private RuntimeMatchAdjudicatorFactory() {
    }

    public static MatchAdjudicator create(MatcherSettings settings) {
        return create(
                settings,
                RuntimeMatchAdjudicatorConfiguration.fromSystemConfiguration(),
                HttpClient.newHttpClient(),
                new ObjectMapper()
        );
    }

    static MatchAdjudicator create(
            MatcherSettings settings,
            RuntimeMatchAdjudicatorConfiguration configuration,
            HttpClient httpClient,
            ObjectMapper objectMapper
    ) {
        if (settings == null || !settings.llmEnabled() || configuration == null || !configuration.isConfigured()) {
            return NoopMatchAdjudicator.INSTANCE;
        }

        return new HttpMatchAdjudicator(httpClient, objectMapper, configuration);
    }
}
