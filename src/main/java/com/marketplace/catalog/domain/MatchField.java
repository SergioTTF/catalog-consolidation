package com.marketplace.catalog.domain;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

public enum MatchField {
    NAME("name"),
    BRAND("brand"),
    CATEGORY("category");

    private final String cliValue;

    MatchField(String cliValue) {
        this.cliValue = cliValue;
    }

    public String cliValue() {
        return cliValue;
    }

    public static Set<MatchField> defaultSelection() {
        return immutableCopy(EnumSet.allOf(MatchField.class));
    }

    public static Set<MatchField> immutableCopy(Set<MatchField> fields) {
        if (fields == null || fields.isEmpty()) {
            throw new IllegalArgumentException("matchFields must not be empty.");
        }

        return Collections.unmodifiableSet(EnumSet.copyOf(fields));
    }

    public static MatchField fromCliValue(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Match field names must not be blank.");
        }

        String normalizedValue = value.trim().toLowerCase(Locale.ROOT);
        for (MatchField field : values()) {
            if (field.cliValue.equals(normalizedValue)) {
                return field;
            }
        }

        throw new IllegalArgumentException("Unknown match field: " + value.trim());
    }

    public static String toCliValueList(Set<MatchField> fields) {
        return immutableCopy(fields).stream()
                .map(MatchField::cliValue)
                .collect(Collectors.joining(","));
    }
}
