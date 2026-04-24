package com.marketplace.catalog.cli;

import com.marketplace.catalog.domain.MatchField;

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Set;

public record ImportOptions(Path databasePath, Path inputPath, Set<MatchField> matchFields) {

    public ImportOptions {
        matchFields = MatchField.immutableCopy(matchFields);
    }

    public static ImportOptions parse(String[] args) {
        Path databasePath = null;
        Path inputPath = null;
        Set<MatchField> matchFields = MatchField.defaultSelection();

        for (int index = 0; index < args.length; index++) {
            String argument = args[index];
            if ("--db".equals(argument)) {
                databasePath = nextPath(args, ++index, "--db");
            } else if ("--input".equals(argument)) {
                inputPath = nextPath(args, ++index, "--input");
            } else if ("--match-fields".equals(argument)) {
                matchFields = parseMatchFields(nextValue(args, ++index, "--match-fields"));
            } else {
                throw new IllegalArgumentException("Unknown argument: " + argument);
            }
        }

        if (databasePath == null || inputPath == null) {
            throw new IllegalArgumentException("Both --db and --input are required.");
        }

        return new ImportOptions(databasePath, inputPath, matchFields);
    }

    private static Path nextPath(String[] args, int index, String flagName) {
        return Path.of(nextValue(args, index, flagName));
    }

    private static String nextValue(String[] args, int index, String flagName) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Missing value for " + flagName);
        }
        return args[index];
    }

    private static Set<MatchField> parseMatchFields(String rawValue) {
        if (rawValue == null || rawValue.isBlank()) {
            throw new IllegalArgumentException("Match fields must not be empty.");
        }

        EnumSet<MatchField> resolvedFields = EnumSet.noneOf(MatchField.class);
        for (String token : rawValue.split(",")) {
            if (token == null || token.isBlank()) {
                throw new IllegalArgumentException("Match fields must not be empty.");
            }

            MatchField field = MatchField.fromCliValue(token);
            if (!resolvedFields.add(field)) {
                throw new IllegalArgumentException("Duplicate match field: " + field.cliValue());
            }
        }

        if (resolvedFields.isEmpty()) {
            throw new IllegalArgumentException("Match fields must not be empty.");
        }

        return MatchField.immutableCopy(resolvedFields);
    }
}
