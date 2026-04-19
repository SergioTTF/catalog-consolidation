package com.marketplace.catalog.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Locale;

public enum MatchReason {
    NORMALIZED_KEY_MATCH,
    NO_BLOCKING_CANDIDATE,
    HEURISTIC_AUTO_MATCH,
    HEURISTIC_REVIEW_REQUIRED,
    HEURISTIC_CREATE_NEW,
    LLM_ADJUDICATION_USED,
    LLM_ADJUDICATION_MATCH,
    LLM_ADJUDICATION_CREATE_NEW,
    LLM_ADJUDICATION_REVIEW_REQUIRED,
    LLM_ADJUDICATION_SKIPPED,
    SHARED_BRAND,
    SHARED_CATEGORY,
    SHARED_MODEL_IDENTIFIER,
    OVERLAPPING_IMPORTANT_TOKENS,
    COMPATIBLE_SIZE,
    COMPATIBLE_CAPACITY,
    COMPATIBLE_PACK_COUNT,
    SHARED_VARIANT_MARKERS,
    VARIANT_MISMATCH,
    SHARED_IMPORTANT_TOKENS,
    SIZE_MATCH,
    CAPACITY_MATCH,
    PACK_COUNT_MATCH,
    CONFLICTING_MODEL_NUMBER,
    CONFLICTING_SIZE,
    CONFLICTING_CAPACITY,
    CONFLICTING_PACK_COUNT,
    TOP_CANDIDATES_PRESENT;

    @JsonValue
    public String value() {
        return name();
    }

    @JsonCreator
    public static MatchReason fromValue(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Match reason value cannot be blank.");
        }

        return MatchReason.valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
