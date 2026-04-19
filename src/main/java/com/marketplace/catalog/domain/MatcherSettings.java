package com.marketplace.catalog.domain;

public record MatcherSettings(
        double autoMatchThreshold,
        double autoMatchMargin,
        double reviewThreshold,
        boolean llmEnabled,
        int llmCandidateLimit,
        double llmMinimumConfidenceToAdopt
) {

    public MatcherSettings {
        if (llmCandidateLimit < 1) {
            throw new IllegalArgumentException("llmCandidateLimit must be at least 1.");
        }
        if (autoMatchThreshold <= 0.0 || autoMatchThreshold > 1.0) {
            throw new IllegalArgumentException("autoMatchThreshold must be within (0, 1].");
        }
        if (autoMatchMargin < 0.0 || autoMatchMargin > 1.0) {
            throw new IllegalArgumentException("autoMatchMargin must be within [0, 1].");
        }
        if (reviewThreshold < 0.0 || reviewThreshold > 1.0) {
            throw new IllegalArgumentException("reviewThreshold must be within [0, 1].");
        }
        if (llmMinimumConfidenceToAdopt < 0.0 || llmMinimumConfidenceToAdopt > 1.0) {
            throw new IllegalArgumentException("llmMinimumConfidenceToAdopt must be within [0, 1].");
        }
    }

    public static MatcherSettings defaults() {
        return new MatcherSettings(0.84, 0.08, 0.58, false, 3, 0.72);
    }

    public static MatcherSettings fromSystemProperties() {
        MatcherSettings defaults = defaults();
        return new MatcherSettings(
                readDouble("catalog.matcher.auto-match-threshold", "CATALOG_MATCHER_AUTO_MATCH_THRESHOLD", defaults.autoMatchThreshold()),
                readDouble("catalog.matcher.auto-match-margin", "CATALOG_MATCHER_AUTO_MATCH_MARGIN", defaults.autoMatchMargin()),
                readDouble("catalog.matcher.review-threshold", "CATALOG_MATCHER_REVIEW_THRESHOLD", defaults.reviewThreshold()),
                readBoolean("catalog.matcher.llm-enabled", "CATALOG_MATCHER_LLM_ENABLED", defaults.llmEnabled()),
                readInt("catalog.matcher.llm-candidate-limit", "CATALOG_MATCHER_LLM_CANDIDATE_LIMIT", defaults.llmCandidateLimit()),
                readDouble(
                        "catalog.matcher.llm-min-confidence",
                        "CATALOG_MATCHER_LLM_MIN_CONFIDENCE",
                        defaults.llmMinimumConfidenceToAdopt()
                )
        );
    }

    private static boolean readBoolean(String systemPropertyName, String envName, boolean defaultValue) {
        String value = firstNonBlank(System.getProperty(systemPropertyName), System.getenv(envName));
        return value == null ? defaultValue : Boolean.parseBoolean(value);
    }

    private static int readInt(String systemPropertyName, String envName, int defaultValue) {
        String value = firstNonBlank(System.getProperty(systemPropertyName), System.getenv(envName));
        return value == null ? defaultValue : Integer.parseInt(value.trim());
    }

    private static double readDouble(String systemPropertyName, String envName, double defaultValue) {
        String value = firstNonBlank(System.getProperty(systemPropertyName), System.getenv(envName));
        return value == null ? defaultValue : Double.parseDouble(value.trim());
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
