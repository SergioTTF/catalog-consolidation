package com.marketplace.catalog.cli;

import java.nio.file.Path;

public record ImportOptions(Path databasePath, Path inputPath) {

    public static ImportOptions parse(String[] args) {
        Path databasePath = null;
        Path inputPath = null;

        for (int index = 0; index < args.length; index++) {
            String argument = args[index];
            if ("--db".equals(argument)) {
                databasePath = nextPath(args, ++index, "--db");
            } else if ("--input".equals(argument)) {
                inputPath = nextPath(args, ++index, "--input");
            } else {
                throw new IllegalArgumentException("Unknown argument: " + argument);
            }
        }

        if (databasePath == null || inputPath == null) {
            throw new IllegalArgumentException("Both --db and --input are required.");
        }

        return new ImportOptions(databasePath, inputPath);
    }

    private static Path nextPath(String[] args, int index, String flagName) {
        if (index >= args.length) {
            throw new IllegalArgumentException("Missing value for " + flagName);
        }
        return Path.of(args[index]);
    }
}

