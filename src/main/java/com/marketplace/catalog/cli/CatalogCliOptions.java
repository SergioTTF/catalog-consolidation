package com.marketplace.catalog.cli;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class CatalogCliOptions {

    private CatalogCliOptions() {
    }

    public static Command parse(String[] args) {
        if (args.length == 0) {
            throw new IllegalArgumentException("Arguments are required.");
        }

        if ("review".equals(args[0])) {
            return parseReview(args);
        }

        return new ImportCommand(ImportOptions.parse(args));
    }

    private static Command parseReview(String[] args) {
        if (args.length < 2) {
            throw new IllegalArgumentException(
                    "Missing review action. Expected one of: list, approve-match, approve-new-product."
            );
        }

        String action = args[1];
        String[] reviewArgs = slice(args, 2);

        return switch (action) {
            case "list" -> new ListPendingReviewsCommand(requiredPath(parseFlags(reviewArgs, Set.of("--db")), "--db"));
            case "approve-match" -> parseApproveMatch(reviewArgs);
            case "approve-new-product" -> parseApproveNewProduct(reviewArgs);
            default -> throw new IllegalArgumentException(
                    "Unknown review action: " + action + ". Expected one of: list, approve-match, approve-new-product."
            );
        };
    }

    private static ApproveMatchCommand parseApproveMatch(String[] args) {
        Map<String, String> values = parseFlags(args, Set.of("--db", "--seller", "--external-id", "--product-id"));
        return new ApproveMatchCommand(
                requiredPath(values, "--db"),
                requiredValue(values, "--seller"),
                requiredValue(values, "--external-id"),
                requiredLong(values, "--product-id")
        );
    }

    private static ApproveNewProductCommand parseApproveNewProduct(String[] args) {
        Map<String, String> values = parseFlags(args, Set.of("--db", "--seller", "--external-id"));
        return new ApproveNewProductCommand(
                requiredPath(values, "--db"),
                requiredValue(values, "--seller"),
                requiredValue(values, "--external-id")
        );
    }

    private static Map<String, String> parseFlags(String[] args, Set<String> allowedFlags) {
        Map<String, String> values = new LinkedHashMap<>();

        for (int index = 0; index < args.length; index += 2) {
            String flagName = args[index];
            if (!allowedFlags.contains(flagName)) {
                throw new IllegalArgumentException("Unknown argument: " + flagName);
            }

            if (index + 1 >= args.length) {
                throw new IllegalArgumentException("Missing value for " + flagName);
            }

            String value = args[index + 1];
            if (values.put(flagName, value) != null) {
                throw new IllegalArgumentException("Duplicate argument: " + flagName);
            }
        }

        return values;
    }

    private static Path requiredPath(Map<String, String> values, String flagName) {
        return Path.of(requiredValue(values, flagName));
    }

    private static String requiredValue(Map<String, String> values, String flagName) {
        String value = values.get(flagName);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing value for " + flagName);
        }

        return value;
    }

    private static long requiredLong(Map<String, String> values, String flagName) {
        String value = requiredValue(values, flagName);
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid numeric value for " + flagName + ": " + value, exception);
        }
    }

    private static String[] slice(String[] args, int startIndex) {
        int length = Math.max(args.length - startIndex, 0);
        String[] slice = new String[length];
        System.arraycopy(args, startIndex, slice, 0, length);
        return slice;
    }

    public sealed interface Command permits ImportCommand, ListPendingReviewsCommand, ApproveMatchCommand, ApproveNewProductCommand {
    }

    public record ImportCommand(ImportOptions options) implements Command {
    }

    public record ListPendingReviewsCommand(Path databasePath) implements Command {
    }

    public record ApproveMatchCommand(
            Path databasePath,
            String sellerName,
            String externalSellerProductId,
            long productId
    ) implements Command {
    }

    public record ApproveNewProductCommand(
            Path databasePath,
            String sellerName,
            String externalSellerProductId
    ) implements Command {
    }
}
