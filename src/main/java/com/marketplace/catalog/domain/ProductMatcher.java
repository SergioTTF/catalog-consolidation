package com.marketplace.catalog.domain;

import com.marketplace.catalog.model.CatalogProduct;
import com.marketplace.catalog.model.IncomingProduct;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public final class ProductMatcher {

    private static final Pattern TOKEN_SPLIT = Pattern.compile("\\s+");
    private static final Pattern STORAGE_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(tb|gb|mb)");
    private static final Pattern SCREEN_SIZE_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*(?:in|inch|inches|\")");
    private static final Pattern MODEL_LIKE_PATTERN = Pattern.compile("(?=.*[a-z])(?=.*\\d)[a-z0-9][a-z0-9-]*");
    private static final Pattern TRAILING_NUMERIC_PATTERN = Pattern.compile(".*\\b(\\d{2,3})\\b$");

    private static final Set<String> GENERIC_TOKENS = Set.of(
            "new",
            "original",
            "official",
            "premium",
            "smart",
            "series",
            "edition",
            "product",
            "the",
            "and",
            "with",
            "for",
            "from",
            "pack"
    );
    private static final Set<String> VARIANT_MARKERS = Set.of(
            "ultra",
            "pro",
            "max",
            "mini",
            "plus",
            "lite",
            "air",
            "se",
            "neo",
            "edge"
    );
    private static final Set<String> SCREEN_CONTEXT_TOKENS = Set.of(
            "tv",
            "television",
            "monitor",
            "screen",
            "display"
    );

    private final ProductNormalizer productNormalizer;
    private final MatcherSettings settings;
    private final MatchAdjudicator matchAdjudicator;

    public ProductMatcher(ProductNormalizer productNormalizer) {
        this(productNormalizer, MatcherSettings.defaults(), NoopMatchAdjudicator.INSTANCE);
    }

    public ProductMatcher(
            ProductNormalizer productNormalizer,
            MatcherSettings settings,
            MatchAdjudicator matchAdjudicator
    ) {
        this.productNormalizer = productNormalizer;
        this.settings = settings == null ? MatcherSettings.defaults() : settings;
        this.matchAdjudicator = matchAdjudicator == null ? NoopMatchAdjudicator.INSTANCE : matchAdjudicator;
    }

    public Map<NormalizedProductKey, CatalogProduct> indexByNormalizedKey(Collection<CatalogProduct> products) {
        return indexByNormalizedKey(products, MatchField.defaultSelection());
    }

    public Map<NormalizedProductKey, CatalogProduct> indexByNormalizedKey(
            Collection<CatalogProduct> products,
            Set<MatchField> matchFields
    ) {
        Map<NormalizedProductKey, CatalogProduct> index = new HashMap<>();
        for (CatalogProduct product : products) {
            index.putIfAbsent(productNormalizer.normalize(product, matchFields), product);
        }
        return index;
    }

    public NormalizedProductKey normalizedKey(IncomingProduct incomingProduct) {
        return normalizedKey(incomingProduct, MatchField.defaultSelection());
    }

    public NormalizedProductKey normalizedKey(IncomingProduct incomingProduct, Set<MatchField> matchFields) {
        return productNormalizer.normalize(incomingProduct, matchFields);
    }

    public NormalizedProductKey normalizedKey(CatalogProduct catalogProduct) {
        return normalizedKey(catalogProduct, MatchField.defaultSelection());
    }

    public NormalizedProductKey normalizedKey(CatalogProduct catalogProduct, Set<MatchField> matchFields) {
        return productNormalizer.normalize(catalogProduct, matchFields);
    }

    public MatchDecision decideMatch(
            IncomingProduct incomingProduct,
            Map<NormalizedProductKey, CatalogProduct> index,
            Collection<CatalogProduct> catalogProducts
    ) {
        return decideMatch(incomingProduct, index, catalogProducts, MatchField.defaultSelection());
    }

    public MatchDecision decideMatch(
            IncomingProduct incomingProduct,
            Map<NormalizedProductKey, CatalogProduct> index,
            Collection<CatalogProduct> catalogProducts,
            Set<MatchField> matchFields
    ) {
        NormalizedProductKey key = normalizedKey(incomingProduct, matchFields);
        CatalogProduct exactMatch = index.get(key);
        if (exactMatch != null) {
            return MatchDecision.autoMatch(exactMatch, 1.0, List.of(MatchReason.NORMALIZED_KEY_MATCH));
        }

        return decideHeuristicMatch(incomingProduct, catalogProducts);
    }

    private MatchDecision decideHeuristicMatch(
            IncomingProduct incomingProduct,
            Collection<CatalogProduct> catalogProducts
    ) {
        ProductProfile incomingProfile = ProductProfile.from(incomingProduct, productNormalizer);
        List<ScoredCandidate> scoredCandidates = scoreCandidates(incomingProfile, catalogProducts);

        if (scoredCandidates.isEmpty()) {
            return MatchDecision.createNew(0.10, List.of(MatchReason.NO_BLOCKING_CANDIDATE));
        }

        scoredCandidates.sort(Comparator
                .comparingDouble(ScoredCandidate::score).reversed()
                .thenComparing(candidate -> candidate.product().id()));

        ScoredCandidate bestCandidate = scoredCandidates.get(0);
        ScoredCandidate secondBestCandidate = scoredCandidates.size() > 1 ? scoredCandidates.get(1) : null;

        if (bestCandidate.score() >= settings.autoMatchThreshold()
                && !hasVariantMismatch(bestCandidate.block())
                && (secondBestCandidate == null
                || bestCandidate.score() - secondBestCandidate.score() >= settings.autoMatchMargin())) {
            return MatchDecision.autoMatch(
                    bestCandidate.product(),
                    roundConfidence(bestCandidate.score()),
                    buildReasons(MatchReason.HEURISTIC_AUTO_MATCH, bestCandidate)
            );
        }

        boolean llmBorderlineCase = isLlmBorderlineCase(bestCandidate, secondBestCandidate);
        if (llmBorderlineCase) {
            Optional<MatchDecision> llmDecision = adjudicateWithLlm(incomingProduct, scoredCandidates, bestCandidate.score());
            if (llmDecision.isPresent()) {
                return llmDecision.get();
            }
        }

        if (bestCandidate.score() >= settings.reviewThreshold()) {
            List<Long> candidateIds = scoredCandidates.stream()
                    .limit(5)
                    .map(candidate -> candidate.product().id())
                    .toList();

            return MatchDecision.reviewRequired(
                    candidateIds,
                    roundConfidence(bestCandidate.score()),
                    buildReasons(
                            MatchReason.HEURISTIC_REVIEW_REQUIRED,
                            bestCandidate,
                            scoredCandidates.subList(0, candidateIds.size()),
                            llmBorderlineCase ? List.of(MatchReason.LLM_ADJUDICATION_SKIPPED) : List.of()
                    )
            );
        }

        return MatchDecision.createNew(
                roundConfidence(Math.max(0.10, 1.0 - bestCandidate.score())),
                buildReasons(
                        MatchReason.HEURISTIC_CREATE_NEW,
                        bestCandidate,
                        List.of(bestCandidate),
                        llmBorderlineCase ? List.of(MatchReason.LLM_ADJUDICATION_SKIPPED) : List.of()
                )
        );
    }

    private List<ScoredCandidate> scoreCandidates(ProductProfile incomingProfile, Collection<CatalogProduct> catalogProducts) {
        List<ScoredCandidate> candidates = new ArrayList<>();

        for (CatalogProduct catalogProduct : catalogProducts) {
            ProductProfile catalogProfile = ProductProfile.from(catalogProduct, productNormalizer);
            CandidateBlock block = CandidateBlock.from(incomingProfile, catalogProfile);
            if (block.reasons().isEmpty()) {
                continue;
            }

            double score = scoreCandidate(incomingProfile, catalogProfile, block);
            if (score <= 0.0 && block.hardConflicts().isEmpty()) {
                continue;
            }

            candidates.add(new ScoredCandidate(catalogProduct, score, block.reasons(), block.hardConflicts(), block));
        }

        return candidates;
    }

    private double scoreCandidate(ProductProfile incomingProfile, ProductProfile catalogProfile, CandidateBlock block) {
        if (!block.hardConflicts().isEmpty()) {
            return 0.0;
        }

        double score = 0.0;

        if (equalsIgnoreCase(incomingProfile.raw().brand(), catalogProfile.raw().brand())) {
            score += 0.16;
        }

        if (equalsIgnoreCase(incomingProfile.raw().category(), catalogProfile.raw().category())) {
            score += 0.14;
        }

        Set<String> sharedTokens = sharedTokens(incomingProfile.importantTokens(), catalogProfile.importantTokens());
        score += Math.min(0.22, sharedTokens.size() * 0.05);
        score += lexicalSimilarity(incomingProfile.importantTokens(), catalogProfile.importantTokens()) * 0.20;

        Set<String> sharedModelIdentifiers = sharedTokens(incomingProfile.modelIdentifiers(), catalogProfile.modelIdentifiers());
        if (!sharedModelIdentifiers.isEmpty()) {
            score += 0.26;
        }

        if (incomingProfile.sizeInInches() != null
                && catalogProfile.sizeInInches() != null
                && Objects.equals(incomingProfile.sizeInInches(), catalogProfile.sizeInInches())) {
            score += 0.10;
        }

        if (incomingProfile.capacityValue() != null
                && catalogProfile.capacityValue() != null
                && Objects.equals(incomingProfile.capacityValue(), catalogProfile.capacityValue())
                && Objects.equals(incomingProfile.capacityUnit(), catalogProfile.capacityUnit())) {
            score += 0.12;
        }

        if (incomingProfile.packCount() != null
                && catalogProfile.packCount() != null
                && Objects.equals(incomingProfile.packCount(), catalogProfile.packCount())) {
            score += 0.06;
        }

        Set<String> sharedVariants = sharedTokens(incomingProfile.variantMarkers(), catalogProfile.variantMarkers());
        score += Math.min(0.08, sharedVariants.size() * 0.04);
        if (incomingProfile.variantMarkers().isEmpty() ^ catalogProfile.variantMarkers().isEmpty()) {
            score -= 0.12;
        } else if (!incomingProfile.variantMarkers().isEmpty()
                && !catalogProfile.variantMarkers().isEmpty()
                && sharedVariants.isEmpty()) {
            score -= 0.10;
        }

        if (sharedTokens.size() >= 3) {
            score += 0.10;
        } else if (sharedTokens.size() == 2) {
            score += 0.05;
        }

        if (!sharedModelIdentifiers.isEmpty() && sharedTokens.size() >= 2) {
            score += 0.08;
        }

        return Math.min(score, 0.99);
    }

    private boolean isLlmBorderlineCase(ScoredCandidate bestCandidate, ScoredCandidate secondBestCandidate) {
        if (!settings.llmEnabled()) {
            return false;
        }

        double bestScore = bestCandidate.score();
        if (bestScore < settings.reviewThreshold()) {
            return false;
        }

        if (bestScore < settings.autoMatchThreshold()) {
            return true;
        }

        if (hasVariantMismatch(bestCandidate.block())) {
            return true;
        }

        return secondBestCandidate != null
                && bestScore - secondBestCandidate.score() < settings.autoMatchMargin();
    }

    private Optional<MatchDecision> adjudicateWithLlm(
            IncomingProduct incomingProduct,
            List<ScoredCandidate> scoredCandidates,
            double bestScore
    ) {
        List<ScoredCandidate> llmCandidates = scoredCandidates.stream()
                .filter(candidate -> candidate.hardConflicts().isEmpty())
                .filter(candidate -> candidate.score() > 0.0)
                .limit(settings.llmCandidateLimit())
                .toList();

        if (llmCandidates.isEmpty()) {
            return Optional.empty();
        }

        List<MatchAdjudicationCandidate> requestCandidates = llmCandidates.stream()
                .map(candidate -> new MatchAdjudicationCandidate(
                        candidate.product(),
                        candidate.score(),
                        candidate.blockReasons(),
                        candidate.hardConflicts()
                ))
                .toList();

        Optional<MatchAdjudication> adjudication = matchAdjudicator.adjudicate(
                new MatchAdjudicationRequest(incomingProduct, requestCandidates, bestScore)
        );

        if (adjudication.isEmpty()) {
            return Optional.empty();
        }

        MatchAdjudication result = adjudication.get();
        if (result.confidence() < settings.llmMinimumConfidenceToAdopt()) {
            return Optional.empty();
        }

        Map<Long, ScoredCandidate> candidateIndex = llmCandidates.stream()
                .collect(Collectors.toMap(candidate -> candidate.product().id(), candidate -> candidate));

        List<MatchReason> llmReasons = mergeReasons(
                List.of(MatchReason.LLM_ADJUDICATION_USED),
                result.reasons()
        );

        if (result.outcome() == MatchAdjudicationOutcome.MATCH_EXISTING && result.matchedProductId() != null) {
            ScoredCandidate chosenCandidate = candidateIndex.get(result.matchedProductId());
            if (chosenCandidate == null) {
                return Optional.empty();
            }

            return Optional.of(MatchDecision.autoMatch(
                    chosenCandidate.product(),
                    roundConfidence(result.confidence()),
                    buildReasons(
                            MatchReason.HEURISTIC_AUTO_MATCH,
                            chosenCandidate,
                            llmCandidates,
                            mergeReasons(llmReasons, List.of(MatchReason.LLM_ADJUDICATION_MATCH))
                    )
            ));
        }

        if (result.outcome() == MatchAdjudicationOutcome.CREATE_NEW) {
            return Optional.of(MatchDecision.createNew(
                    roundConfidence(result.confidence()),
                    buildReasons(
                            MatchReason.HEURISTIC_CREATE_NEW,
                            llmCandidates.get(0),
                            llmCandidates,
                            mergeReasons(llmReasons, List.of(MatchReason.LLM_ADJUDICATION_CREATE_NEW))
                    )
            ));
        }

        List<Long> candidateIds = llmCandidates.stream()
                .map(candidate -> candidate.product().id())
                .toList();

        return Optional.of(MatchDecision.reviewRequired(
                candidateIds,
                roundConfidence(result.confidence()),
                buildReasons(
                        MatchReason.HEURISTIC_REVIEW_REQUIRED,
                        llmCandidates.get(0),
                        llmCandidates,
                        mergeReasons(llmReasons, List.of(MatchReason.LLM_ADJUDICATION_REVIEW_REQUIRED))
                )
        ));
    }

    private List<MatchReason> buildReasons(MatchReason decisionReason, ScoredCandidate candidate) {
        return buildReasons(decisionReason, candidate, List.of(candidate), List.of());
    }

    private List<MatchReason> buildReasons(
            MatchReason decisionReason,
            ScoredCandidate candidate,
            List<ScoredCandidate> candidates,
            List<MatchReason> extraReasons
    ) {
        List<MatchReason> reasons = new ArrayList<>();
        reasons.add(decisionReason);
        reasons.addAll(candidate.blockReasons());
        reasons.addAll(candidate.hardConflicts());
        reasons.addAll(sharedSignalReasons(candidate));
        reasons.addAll(extraReasons);

        if (candidates.size() > 1) {
            reasons.add(MatchReason.TOP_CANDIDATES_PRESENT);
        }

        return reasons.stream().distinct().collect(Collectors.toList());
    }

    private List<MatchReason> mergeReasons(List<MatchReason> left, List<MatchReason> right) {
        List<MatchReason> reasons = new ArrayList<>(left);
        reasons.addAll(right);
        return reasons.stream().distinct().collect(Collectors.toList());
    }

    private List<MatchReason> sharedSignalReasons(ScoredCandidate candidate) {
        List<MatchReason> reasons = new ArrayList<>();
        ProductProfile incomingProfile = candidate.block().incomingProfile();
        ProductProfile catalogProfile = candidate.block().catalogProfile();

        Set<String> sharedTokens = sharedTokens(incomingProfile.importantTokens(), catalogProfile.importantTokens());
        if (!sharedTokens.isEmpty()) {
            reasons.add(MatchReason.SHARED_IMPORTANT_TOKENS);
        }

        Set<String> sharedModelIdentifiers = sharedTokens(incomingProfile.modelIdentifiers(), catalogProfile.modelIdentifiers());
        if (!sharedModelIdentifiers.isEmpty()) {
            reasons.add(MatchReason.SHARED_MODEL_IDENTIFIER);
        }

        if (Objects.equals(incomingProfile.sizeInInches(), catalogProfile.sizeInInches()) && incomingProfile.sizeInInches() != null) {
            reasons.add(MatchReason.SIZE_MATCH);
        }

        if (Objects.equals(incomingProfile.capacityValue(), catalogProfile.capacityValue())
                && Objects.equals(incomingProfile.capacityUnit(), catalogProfile.capacityUnit())
                && incomingProfile.capacityValue() != null) {
            reasons.add(MatchReason.CAPACITY_MATCH);
        }

        if (Objects.equals(incomingProfile.packCount(), catalogProfile.packCount()) && incomingProfile.packCount() != null) {
            reasons.add(MatchReason.PACK_COUNT_MATCH);
        }

        Set<String> sharedVariants = sharedTokens(incomingProfile.variantMarkers(), catalogProfile.variantMarkers());
        if (!sharedVariants.isEmpty()) {
            reasons.add(MatchReason.SHARED_VARIANT_MARKERS);
        }

        return reasons;
    }

    private static Set<String> sharedTokens(Set<String> left, Set<String> right) {
        Set<String> intersection = new LinkedHashSet<>(left);
        intersection.retainAll(right);
        return intersection;
    }

    private boolean hasVariantMismatch(CandidateBlock block) {
        if (block == null) {
            return false;
        }

        Set<String> incomingVariants = block.incomingProfile().variantMarkers();
        Set<String> catalogVariants = block.catalogProfile().variantMarkers();
        if (incomingVariants.isEmpty() && catalogVariants.isEmpty()) {
            return false;
        }

        if (incomingVariants.isEmpty() ^ catalogVariants.isEmpty()) {
            return true;
        }

        return sharedTokens(incomingVariants, catalogVariants).isEmpty();
    }

    private double lexicalSimilarity(Set<String> left, Set<String> right) {
        if (left.isEmpty() && right.isEmpty()) {
            return 0.0;
        }

        Set<String> intersection = sharedTokens(left, right);
        Set<String> union = new LinkedHashSet<>(left);
        union.addAll(right);
        if (union.isEmpty()) {
            return 0.0;
        }

        return (double) intersection.size() / union.size();
    }

    private double roundConfidence(double confidence) {
        return Math.max(0.0, Math.min(1.0, Math.round(confidence * 100.0) / 100.0));
    }

    private static boolean equalsIgnoreCase(String left, String right) {
        if (left == null && right == null) {
            return true;
        }
        if (left == null || right == null) {
            return false;
        }

        return left.equalsIgnoreCase(right);
    }

    private record ScoredCandidate(
            CatalogProduct product,
            double score,
            List<MatchReason> blockReasons,
            List<MatchReason> hardConflicts,
            CandidateBlock block
    ) {
    }

    private record CandidateBlock(
            ProductProfile incomingProfile,
            ProductProfile catalogProfile,
            List<MatchReason> reasons,
            List<MatchReason> hardConflicts
    ) {
        private static CandidateBlock from(ProductProfile incomingProfile, ProductProfile catalogProfile) {
            List<MatchReason> reasons = new ArrayList<>();
            List<MatchReason> hardConflicts = new ArrayList<>();

            if (equalsIgnoreCase(incomingProfile.raw().brand(), catalogProfile.raw().brand())) {
                reasons.add(MatchReason.SHARED_BRAND);
            }
            if (equalsIgnoreCase(incomingProfile.raw().category(), catalogProfile.raw().category())) {
                reasons.add(MatchReason.SHARED_CATEGORY);
            }

            Set<String> sharedModelIdentifiers = sharedTokens(incomingProfile.modelIdentifiers(), catalogProfile.modelIdentifiers());
            if (!sharedModelIdentifiers.isEmpty()) {
                reasons.add(MatchReason.SHARED_MODEL_IDENTIFIER);
            } else if (!incomingProfile.modelIdentifiers().isEmpty() && !catalogProfile.modelIdentifiers().isEmpty()) {
                hardConflicts.add(MatchReason.CONFLICTING_MODEL_NUMBER);
            }

            Set<String> sharedImportantTokens = sharedTokens(incomingProfile.importantTokens(), catalogProfile.importantTokens());
            if (!sharedImportantTokens.isEmpty()) {
                reasons.add(MatchReason.OVERLAPPING_IMPORTANT_TOKENS);
            }

            if (incomingProfile.sizeInInches() != null && catalogProfile.sizeInInches() != null) {
                if (Math.abs(incomingProfile.sizeInInches() - catalogProfile.sizeInInches()) < 0.25) {
                    reasons.add(MatchReason.COMPATIBLE_SIZE);
                } else {
                    hardConflicts.add(MatchReason.CONFLICTING_SIZE);
                }
            }

            if (incomingProfile.capacityValue() != null && catalogProfile.capacityValue() != null) {
                if (Objects.equals(incomingProfile.capacityValue(), catalogProfile.capacityValue())
                        && Objects.equals(incomingProfile.capacityUnit(), catalogProfile.capacityUnit())) {
                    reasons.add(MatchReason.COMPATIBLE_CAPACITY);
                } else {
                    hardConflicts.add(MatchReason.CONFLICTING_CAPACITY);
                }
            }

            if (incomingProfile.packCount() != null && catalogProfile.packCount() != null) {
                if (Objects.equals(incomingProfile.packCount(), catalogProfile.packCount())) {
                    reasons.add(MatchReason.COMPATIBLE_PACK_COUNT);
                } else {
                    hardConflicts.add(MatchReason.CONFLICTING_PACK_COUNT);
                }
            }

            Set<String> sharedVariants = sharedTokens(incomingProfile.variantMarkers(), catalogProfile.variantMarkers());
            if (!sharedVariants.isEmpty()) {
                reasons.add(MatchReason.SHARED_VARIANT_MARKERS);
            } else if (!incomingProfile.variantMarkers().isEmpty() || !catalogProfile.variantMarkers().isEmpty()) {
                reasons.add(MatchReason.VARIANT_MISMATCH);
            }

            if (reasons.isEmpty() && hardConflicts.isEmpty()) {
                return new CandidateBlock(incomingProfile, catalogProfile, List.of(), List.of());
            }

            return new CandidateBlock(incomingProfile, catalogProfile, List.copyOf(reasons), List.copyOf(hardConflicts));
        }
    }

    private record ProductProfile(
            CatalogProduct raw,
            Set<String> importantTokens,
            Set<String> modelIdentifiers,
            Set<String> variantMarkers,
            Double sizeInInches,
            Double capacityValue,
            String capacityUnit,
            Integer packCount
    ) {
        private static ProductProfile from(IncomingProduct product, ProductNormalizer normalizer) {
            return from(new CatalogProduct(-1L, product.name(), product.brand(), product.category()), normalizer);
        }

        private static ProductProfile from(CatalogProduct product, ProductNormalizer normalizer) {
            String normalizedName = normalizer.normalizeValue(product.name());
            Set<String> tokens = tokenize(normalizedName);
            Set<String> importantTokens = tokens.stream()
                    .filter(token -> token.length() >= 3)
                    .filter(token -> !GENERIC_TOKENS.contains(token))
                    .collect(Collectors.toCollection(LinkedHashSet::new));

            Set<String> modelIdentifiers = new LinkedHashSet<>();
            Set<String> variantMarkers = new LinkedHashSet<>();
            for (String token : tokens) {
                if (MODEL_LIKE_PATTERN.matcher(token).matches()
                        && !token.matches("\\d+(?:\\.\\d+)?(?:tb|gb|mb|kg|g|l|ml|in|inch|inches)?")) {
                    modelIdentifiers.add(token);
                }
                if (VARIANT_MARKERS.contains(token)) {
                    variantMarkers.add(token);
                }
            }

            Double sizeInInches = extractScreenSizeInInches(normalizedName, tokens);
            Capacity capacity = extractCapacity(normalizedName);
            Integer packCount = extractPackCount(normalizedName);

            return new ProductProfile(
                    product,
                    importantTokens,
                    modelIdentifiers,
                    variantMarkers,
                    sizeInInches,
                    capacity.value(),
                    capacity.unit(),
                    packCount
            );
        }

        private static Set<String> tokenize(String normalizedName) {
            if (normalizedName.isBlank()) {
                return Set.of();
            }

            return TOKEN_SPLIT.splitAsStream(normalizedName)
                    .filter(token -> !token.isBlank())
                    .collect(Collectors.toCollection(LinkedHashSet::new));
        }

        private static Double extractScreenSizeInInches(String normalizedName, Set<String> tokens) {
            Matcher matcher = SCREEN_SIZE_PATTERN.matcher(normalizedName);
            if (matcher.find()) {
                return Double.valueOf(matcher.group(1));
            }

            if (tokens.stream().anyMatch(SCREEN_CONTEXT_TOKENS::contains)) {
                Matcher trailingMatcher = TRAILING_NUMERIC_PATTERN.matcher(normalizedName);
                if (trailingMatcher.find()) {
                    return Double.valueOf(trailingMatcher.group(1));
                }
            }

            return null;
        }

        private static Capacity extractCapacity(String normalizedName) {
            Matcher matcher = STORAGE_PATTERN.matcher(normalizedName);
            if (matcher.find()) {
                return new Capacity(Double.valueOf(matcher.group(1)), matcher.group(2).toLowerCase(Locale.ROOT));
            }

            return new Capacity(null, null);
        }

        private static Integer extractPackCount(String normalizedName) {
            Matcher packOfMatcher = Pattern.compile("pack\\s+of\\s+(\\d+)").matcher(normalizedName);
            if (packOfMatcher.find()) {
                return Integer.valueOf(packOfMatcher.group(1));
            }

            Matcher packMatcher = Pattern.compile("(\\d+)\\s*[- ]?pack").matcher(normalizedName);
            if (packMatcher.find()) {
                return Integer.valueOf(packMatcher.group(1));
            }

            return null;
        }
    }

    private record Capacity(Double value, String unit) {
    }
}
