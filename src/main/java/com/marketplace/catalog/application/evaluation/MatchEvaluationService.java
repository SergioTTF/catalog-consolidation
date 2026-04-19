package com.marketplace.catalog.application.evaluation;

import com.marketplace.catalog.domain.MatchAdjudication;
import com.marketplace.catalog.domain.MatchAdjudicator;
import com.marketplace.catalog.domain.MatchDecision;
import com.marketplace.catalog.domain.MatchDecisionType;
import com.marketplace.catalog.domain.MatchReason;
import com.marketplace.catalog.domain.MatcherSettings;
import com.marketplace.catalog.domain.NoopMatchAdjudicator;
import com.marketplace.catalog.domain.ProductMatcher;
import com.marketplace.catalog.domain.ProductNormalizer;
import com.marketplace.catalog.model.ProductMatchReviewOutcome;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

public final class MatchEvaluationService {

    private final Function<MatchBenchmarkCase, ProductMatcher> matcherFactory;

    public MatchEvaluationService() {
        this(MatchEvaluationService::defaultMatcherForCase);
    }

    public MatchEvaluationService(Function<MatchBenchmarkCase, ProductMatcher> matcherFactory) {
        this.matcherFactory = matcherFactory;
    }

    public MatchEvaluationReport evaluate(List<MatchBenchmarkCase> benchmarkCases) {
        List<MatchEvaluationResult> results = new ArrayList<>();
        Map<MatchEvaluationStage, StageAccumulator> accumulators = new EnumMap<>(MatchEvaluationStage.class);

        for (MatchEvaluationStage stage : MatchEvaluationStage.values()) {
            if (stage == MatchEvaluationStage.OVERALL) {
                continue;
            }
            accumulators.put(stage, new StageAccumulator(stage));
        }

        for (MatchBenchmarkCase benchmarkCase : benchmarkCases) {
            ProductMatcher matcher = matcherFactory.apply(benchmarkCase);
            MatchDecision decision = matcher.decideMatch(
                    benchmarkCase.incomingProduct(),
                    matcher.indexByNormalizedKey(benchmarkCase.catalogProducts()),
                    benchmarkCase.catalogProducts()
            );

            MatchEvaluationStage observedStage = observedStage(benchmarkCase, decision);
            boolean predictedMatch = predictedMatch(benchmarkCase, decision);
            Long predictedMatchedProductId = predictedMatchedProductId(benchmarkCase, decision, predictedMatch);
            boolean correct = predictedMatch == benchmarkCase.expectedMatch()
                    && (benchmarkCase.expectedMatch()
                    ? expectedProductMatches(benchmarkCase.expectedMatchedProductId(), predictedMatchedProductId)
                    : predictedMatchedProductId == null);

            MatchEvaluationResult result = new MatchEvaluationResult(
                    benchmarkCase.name(),
                    benchmarkCase.stage(),
                    observedStage,
                    decision.type(),
                    benchmarkCase.expectedMatch(),
                    predictedMatch,
                    correct,
                    benchmarkCase.expectedMatchedProductId(),
                    predictedMatchedProductId,
                    benchmarkCase.reviewOutcome(),
                    decision.reasons()
            );
            results.add(result);
            accumulators.get(benchmarkCase.stage()).accept(result);
        }

        List<MatchEvaluationSummary> stageSummaries = new ArrayList<>();
        for (StageAccumulator accumulator : accumulators.values()) {
            stageSummaries.add(accumulator.summary());
        }

        MatchEvaluationSummary overall = summarize(MatchEvaluationStage.OVERALL, results);
        return new MatchEvaluationReport(overall, stageSummaries, results);
    }

    private MatchEvaluationStage observedStage(MatchBenchmarkCase benchmarkCase, MatchDecision decision) {
        if (decision.reasons().contains(MatchReason.NORMALIZED_KEY_MATCH)) {
            return MatchEvaluationStage.EXACT_MATCH;
        }

        if (decision.reasons().contains(MatchReason.LLM_ADJUDICATION_USED)) {
            return MatchEvaluationStage.LLM_ASSISTED_MATCH;
        }

        if (benchmarkCase.reviewOutcome() != null && decision.type() == MatchDecisionType.REVIEW_REQUIRED) {
            return MatchEvaluationStage.HUMAN_REVIEWED_DECISION;
        }

        return MatchEvaluationStage.HEURISTIC_MATCH;
    }

    private boolean predictedMatch(MatchBenchmarkCase benchmarkCase, MatchDecision decision) {
        if (decision.type() == MatchDecisionType.AUTO_MATCH) {
            return true;
        }

        if (decision.type() == MatchDecisionType.CREATE_NEW) {
            return false;
        }

        if (benchmarkCase.reviewOutcome() == null) {
            return false;
        }

        return benchmarkCase.reviewOutcome() == ProductMatchReviewOutcome.MATCH_ACCEPTED;
    }

    private boolean expectedProductMatches(Long expectedProductId, Long predictedProductId) {
        if (expectedProductId == null) {
            return predictedProductId == null;
        }

        return predictedProductId != null && predictedProductId == expectedProductId;
    }

    private Long predictedMatchedProductId(
            MatchBenchmarkCase benchmarkCase,
            MatchDecision decision,
            boolean predictedMatch
    ) {
        if (!predictedMatch) {
            return null;
        }

        if (decision.type() == MatchDecisionType.AUTO_MATCH && decision.matchedProduct() != null) {
            return decision.matchedProduct().id();
        }

        if (benchmarkCase.reviewOutcome() == ProductMatchReviewOutcome.MATCH_ACCEPTED) {
            return benchmarkCase.expectedMatchedProductId();
        }

        return null;
    }

    private MatchEvaluationSummary summarize(MatchEvaluationStage stage, List<MatchEvaluationResult> results) {
        int totalCases = results.size();
        int positiveCases = 0;
        int negativeCases = 0;
        int truePositives = 0;
        int falsePositives = 0;
        int trueNegatives = 0;
        int falseNegatives = 0;
        int acceptedReviewCount = 0;
        int rejectedReviewCount = 0;

        for (MatchEvaluationResult result : results) {
            if (result.expectedMatch()) {
                positiveCases++;
            } else {
                negativeCases++;
            }

            if (result.reviewOutcome() == ProductMatchReviewOutcome.MATCH_ACCEPTED) {
                acceptedReviewCount++;
            } else if (result.reviewOutcome() == ProductMatchReviewOutcome.MATCH_REJECTED) {
                rejectedReviewCount++;
            }

            if (result.expectedMatch() && result.predictedMatch()) {
                truePositives++;
            } else if (!result.expectedMatch() && !result.predictedMatch()) {
                trueNegatives++;
            } else if (!result.expectedMatch()) {
                falsePositives++;
            } else {
                falseNegatives++;
            }
        }

        return buildSummary(stage, totalCases, positiveCases, negativeCases, truePositives, falsePositives, trueNegatives, falseNegatives, acceptedReviewCount, rejectedReviewCount);
    }

    private MatchEvaluationSummary buildSummary(
            MatchEvaluationStage stage,
            int totalCases,
            int positiveCases,
            int negativeCases,
            int truePositives,
            int falsePositives,
            int trueNegatives,
            int falseNegatives,
            int acceptedReviewCount,
            int rejectedReviewCount
    ) {
        double precision = truePositives + falsePositives == 0 ? 1.0 : (double) truePositives / (truePositives + falsePositives);
        double recall = truePositives + falseNegatives == 0 ? 1.0 : (double) truePositives / (truePositives + falseNegatives);
        return new MatchEvaluationSummary(
                stage,
                totalCases,
                positiveCases,
                negativeCases,
                truePositives,
                falsePositives,
                trueNegatives,
                falseNegatives,
                acceptedReviewCount,
                rejectedReviewCount,
                precision,
                recall
        );
    }

    private static ProductMatcher defaultMatcherForCase(MatchBenchmarkCase benchmarkCase) {
        MatchAdjudicator adjudicator = NoopMatchAdjudicator.INSTANCE;
        MatcherSettings settings = benchmarkCase.matcherSettings() == null
                ? new MatcherSettings(0.84, 0.08, 0.58, false, 3, 0.72)
                : benchmarkCase.matcherSettings();

        if (benchmarkCase.llmAdjudication() != null) {
            MatchAdjudication adjudication = benchmarkCase.llmAdjudication();
            adjudicator = request -> Optional.of(adjudication);
            if (!settings.llmEnabled()) {
                settings = new MatcherSettings(
                        settings.autoMatchThreshold(),
                        settings.autoMatchMargin(),
                        settings.reviewThreshold(),
                        true,
                        settings.llmCandidateLimit(),
                        settings.llmMinimumConfidenceToAdopt()
                );
            }
        }

        return new ProductMatcher(new ProductNormalizer(), settings, adjudicator);
    }

    private final class StageAccumulator {
        private final MatchEvaluationStage stage;
        private final List<MatchEvaluationResult> results = new ArrayList<>();

        private StageAccumulator(MatchEvaluationStage stage) {
            this.stage = stage;
        }

        private void accept(MatchEvaluationResult result) {
            results.add(result);
        }

        private MatchEvaluationSummary summary() {
            return MatchEvaluationService.this.summarize(stage, results);
        }
    }
}
