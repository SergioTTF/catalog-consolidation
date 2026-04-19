package com.marketplace.catalog.runtime;

import java.time.Duration;

record RuntimeMatchAdjudicatorConfiguration(
        String endpoint,
        String apiKey,
        Duration timeout
) {

    RuntimeMatchAdjudicatorConfiguration {
        endpoint = endpoint == null ? "" : endpoint.trim();
        apiKey = apiKey == null ? "" : apiKey.trim();
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException("timeout must be positive.");
        }
    }

    static RuntimeMatchAdjudicatorConfiguration fromSystemConfiguration() {
        return new RuntimeMatchAdjudicatorConfiguration(
                readString("catalog.matcher.llm-endpoint", "CATALOG_MATCHER_LLM_ENDPOINT"),
                readString("catalog.matcher.llm-api-key", "CATALOG_MATCHER_LLM_API_KEY"),
                Duration.ofMillis(readLong("catalog.matcher.llm-timeout-ms", "CATALOG_MATCHER_LLM_TIMEOUT_MS", 8000L))
        );
    }

    boolean isConfigured() {
        return !endpoint.isBlank();
    }

    private static String readString(String systemPropertyName, String envName) {
        String value = firstNonBlank(System.getProperty(systemPropertyName), System.getenv(envName));
        return value == null ? "" : value;
    }

    private static long readLong(String systemPropertyName, String envName, long defaultValue) {
        String value = firstNonBlank(System.getProperty(systemPropertyName), System.getenv(envName));
        return value == null ? defaultValue : Long.parseLong(value.trim());
    }

    private static String firstNonBlank(String left, String right) {
        if (left != null && !left.isBlank()) {
            return left;
        }
        if (right != null && !right.isBlank()) {
            return right;
        }
        return null;
    }
}
