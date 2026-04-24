package com.marketplace.catalog.cli;

import com.marketplace.catalog.domain.MatchField;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImportOptionsTest {

    @Test
    void defaultsToAllExactMatchFieldsWhenTheFlagIsOmitted() {
        ImportOptions options = ImportOptions.parse(new String[]{
                "--db", "catalog.local.db",
                "--input", "ProductEntry.json"
        });

        assertEquals(Path.of("catalog.local.db"), options.databasePath());
        assertEquals(Path.of("ProductEntry.json"), options.inputPath());
        assertEquals(MatchField.defaultSelection(), options.matchFields());
    }

    @Test
    void parsesSelectedMatchFieldsCaseInsensitively() {
        ImportOptions options = ImportOptions.parse(new String[]{
                "--db", "catalog.local.db",
                "--input", "ProductEntry.json",
                "--match-fields", " name , CATEGORY "
        });

        assertEquals(EnumSet.of(MatchField.NAME, MatchField.CATEGORY), options.matchFields());
    }

    @Test
    void rejectsEmptyMatchFields() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> ImportOptions.parse(new String[]{
                        "--db", "catalog.local.db",
                        "--input", "ProductEntry.json",
                        "--match-fields", "   "
                })
        );

        assertEquals("Match fields must not be empty.", exception.getMessage());
    }

    @Test
    void rejectsUnknownMatchFields() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> ImportOptions.parse(new String[]{
                        "--db", "catalog.local.db",
                        "--input", "ProductEntry.json",
                        "--match-fields", "name,color"
                })
        );

        assertEquals("Unknown match field: color", exception.getMessage());
    }

    @Test
    void rejectsDuplicateMatchFields() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> ImportOptions.parse(new String[]{
                        "--db", "catalog.local.db",
                        "--input", "ProductEntry.json",
                        "--match-fields", "name,brand,name"
                })
        );

        assertEquals("Duplicate match field: name", exception.getMessage());
    }
}
