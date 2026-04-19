package com.marketplace.catalog.application.evaluation;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MatchEvaluationServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final MatchEvaluationService evaluationService = new MatchEvaluationService();

    @Test
    void evaluatesTheBenchmarkFixturesAcrossAllMatchStages() throws Exception {
        List<MatchBenchmarkCase> benchmarkCases = loadCases();
        MatchEvaluationReport report = evaluationService.evaluate(benchmarkCases);

        assertEquals(7, report.overall().totalCases());
        assertEquals(5, report.overall().truePositives());
        assertEquals(2, report.overall().trueNegatives());
        assertEquals(0, report.overall().falsePositives());
        assertEquals(0, report.overall().falseNegatives());
        assertEquals(1.0, report.overall().precision());
        assertEquals(1.0, report.overall().recall());

        Map<MatchEvaluationStage, MatchEvaluationSummary> summariesByStage = report.stageSummaries().stream()
                .collect(Collectors.toMap(MatchEvaluationSummary::stage, summary -> summary));

        assertEquals(1, summariesByStage.get(MatchEvaluationStage.EXACT_MATCH).totalCases());
        assertEquals(1, summariesByStage.get(MatchEvaluationStage.EXACT_MATCH).truePositives());
        assertEquals(1.0, summariesByStage.get(MatchEvaluationStage.EXACT_MATCH).precision());
        assertEquals(1.0, summariesByStage.get(MatchEvaluationStage.EXACT_MATCH).recall());

        assertEquals(3, summariesByStage.get(MatchEvaluationStage.HEURISTIC_MATCH).totalCases());
        assertEquals(2, summariesByStage.get(MatchEvaluationStage.HEURISTIC_MATCH).truePositives());
        assertEquals(1, summariesByStage.get(MatchEvaluationStage.HEURISTIC_MATCH).trueNegatives());
        assertEquals(1.0, summariesByStage.get(MatchEvaluationStage.HEURISTIC_MATCH).precision());
        assertEquals(1.0, summariesByStage.get(MatchEvaluationStage.HEURISTIC_MATCH).recall());

        assertEquals(1, summariesByStage.get(MatchEvaluationStage.LLM_ASSISTED_MATCH).totalCases());
        assertEquals(1, summariesByStage.get(MatchEvaluationStage.LLM_ASSISTED_MATCH).truePositives());
        assertEquals(1.0, summariesByStage.get(MatchEvaluationStage.LLM_ASSISTED_MATCH).precision());
        assertEquals(1.0, summariesByStage.get(MatchEvaluationStage.LLM_ASSISTED_MATCH).recall());

        assertEquals(2, summariesByStage.get(MatchEvaluationStage.HUMAN_REVIEWED_DECISION).totalCases());
        assertEquals(1, summariesByStage.get(MatchEvaluationStage.HUMAN_REVIEWED_DECISION).acceptedReviewCount());
        assertEquals(1, summariesByStage.get(MatchEvaluationStage.HUMAN_REVIEWED_DECISION).rejectedReviewCount());
        assertEquals(1, summariesByStage.get(MatchEvaluationStage.HUMAN_REVIEWED_DECISION).truePositives());
        assertEquals(1, summariesByStage.get(MatchEvaluationStage.HUMAN_REVIEWED_DECISION).trueNegatives());

        Map<String, MatchEvaluationResult> resultsByName = report.caseResults().stream()
                .collect(Collectors.toMap(MatchEvaluationResult::name, result -> result));

        assertTrue(report.caseResults().stream().allMatch(MatchEvaluationResult::correct));
        assertEquals(MatchEvaluationStage.EXACT_MATCH, resultsByName.get("exact-normalized-match").observedStage());
        assertEquals(MatchEvaluationStage.HEURISTIC_MATCH, resultsByName.get("heuristic-reordered-words").observedStage());
        assertEquals(MatchEvaluationStage.LLM_ASSISTED_MATCH, resultsByName.get("llm-assisted-alias").observedStage());
        assertEquals(MatchEvaluationStage.HUMAN_REVIEWED_DECISION, resultsByName.get("human-reviewed-accepted-match").observedStage());
        assertNotNull(resultsByName.get("human-reviewed-accepted-match").reviewOutcome());
    }

    private List<MatchBenchmarkCase> loadCases() throws Exception {
        try (InputStream inputStream = getClass().getResourceAsStream("/com/marketplace/catalog/evaluation/match-benchmarks.json")) {
            if (inputStream == null) {
                throw new IllegalStateException("Benchmark fixture resource was not found.");
            }

            return objectMapper.readValue(inputStream, new TypeReference<List<MatchBenchmarkCase>>() {
            });
        }
    }
}
