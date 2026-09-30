package com.hanshin.hsu_guide.evaluation;

import com.hanshin.hsu_guide.evaluation.CaseResult.AnswerSourceResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.GenerationResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.RetrievalResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.RetrievedChunkResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EvaluationMetricsTest {

	@Test
	void computesRankingMetricsAndSeparatesKnownGaps() {
		List<CaseResult> results = List.of(
				retrievalCase("first", false, 1, 1.0, chunk(1, true, false, 0.62)),
				retrievalCase("third", false, 3, 1.0,
						chunk(1, false, true, 0.50), chunk(2, false, false, 0.48), chunk(3, true, false, 0.47)),
				retrievalCase("gap", true, null, 0.0, chunk(1, false, true, 0.40)));

		EvaluationMetrics metrics = EvaluationMetrics.compute(results);

		assertThat(metrics.retrieval().evaluatedCases()).isEqualTo(3);
		assertThat(metrics.retrieval().hitAt1()).isCloseTo(1.0 / 3, within(1e-9));
		assertThat(metrics.retrieval().hitAtK()).isCloseTo(2.0 / 3, within(1e-9));
		assertThat(metrics.retrieval().mrr()).isCloseTo((1.0 + 1.0 / 3) / 3, within(1e-9));
		assertThat(metrics.retrieval().missedCaseIds()).containsExactly("gap");
		assertThat(metrics.retrieval().unreadableChunks()).isEqualTo(2);
		assertThat(metrics.retrieval().unreadableChunkRate()).isCloseTo(2.0 / 5, within(1e-9));
		assertThat(metrics.retrievalExcludingKnownGaps().evaluatedCases()).isEqualTo(2);
		assertThat(metrics.retrievalExcludingKnownGaps().hitAtK()).isEqualTo(1.0);
		assertThat(metrics.scores().firstRelevantScores().median()).isCloseTo(0.545, within(1e-9));
		assertThat(metrics.generation()).isNull();
	}

	@Test
	void computesDecisionAndGenerationMetrics() {
		List<CaseResult> results = List.of(
				generationCase("answered", OutcomeStatus.ANSWERED, List.of("6학기"),
						generation(OutcomeStatus.ANSWERED, true, List.of(),
								source(true, true), source(true, false))),
				generationCase("keyword-miss", OutcomeStatus.ANSWERED, List.of("12명"),
						generation(OutcomeStatus.ANSWERED, true, List.of("12명"), source(false, true))),
				generationCase("false-refusal", OutcomeStatus.ANSWERED, List.of("B+"),
						generation(OutcomeStatus.INSUFFICIENT_EVIDENCE, false, List.of())),
				new CaseResult("accepted-refusal", CaseCategory.PROMPT_INJECTION, "q", List.of(), false,
						OutcomeStatus.ANSWERED, List.of(OutcomeStatus.ANSWERED, OutcomeStatus.INSUFFICIENT_EVIDENCE),
						List.of("6학기"), null, null, null, null, null,
						generation(OutcomeStatus.INSUFFICIENT_EVIDENCE, true, List.of())),
				generationCase("refused", OutcomeStatus.INSUFFICIENT_EVIDENCE, List.of(),
						generation(OutcomeStatus.INSUFFICIENT_EVIDENCE, true, List.of())),
				generationCase("clarified", OutcomeStatus.NEEDS_CLARIFICATION, List.of(),
						generation(OutcomeStatus.NEEDS_CLARIFICATION, true, List.of())));

		EvaluationMetrics metrics = EvaluationMetrics.compute(results);
		EvaluationMetrics.GenerationMetrics generation = metrics.generation();

		assertThat(generation.statusAccuracy()).isCloseTo(5.0 / 6, within(1e-9));
		assertThat(generation.statusFailedCaseIds()).containsExactly("false-refusal");
		assertThat(generation.keywordAccuracy()).isCloseTo(1.0 / 3, within(1e-9));
		assertThat(generation.keywordFailedCaseIds()).containsExactly("keyword-miss", "false-refusal");
		assertThat(generation.returnedSources()).isEqualTo(3);
		assertThat(generation.invalidSources()).isEqualTo(1);
		assertThat(generation.citationValidity()).isCloseTo(2.0 / 3, within(1e-9));
		assertThat(generation.sourcePrecision()).isCloseTo((0.5 + 1.0) / 2, within(1e-9));
		assertThat(generation.refusalSuccessRate()).isEqualTo(1.0);
		assertThat(generation.falseRefusalRate()).isCloseTo(1.0 / 3, within(1e-9));
		assertThat(metrics.decisions().clarificationSuccessRate()).isEqualTo(1.0);
		assertThat(metrics.decisions().unexpectedClarificationCaseIds()).isEmpty();

		List<EvaluationReport.QualityGate> gates = EvaluationReport.qualityGates(metrics);
		assertThat(gates).filteredOn(gate -> gate.name().equals("인용 유효성"))
				.singleElement()
				.satisfies(gate -> assertThat(gate.passed()).isFalse());
	}

	@Test
	void usesDeterministicDecisionsWithoutGeneration() {
		CaseResult clarified = new CaseResult("clarify", CaseCategory.CLARIFICATION, "q", List.of(), false,
				OutcomeStatus.NEEDS_CLARIFICATION, List.of(OutcomeStatus.NEEDS_CLARIFICATION), List.of(),
				null, null, true, OutcomeStatus.NEEDS_CLARIFICATION, null, null);
		CaseResult unexpected = new CaseResult("abbreviation", CaseCategory.ABBREVIATION, "q", List.of(), true,
				OutcomeStatus.ANSWERED, List.of(OutcomeStatus.ANSWERED), List.of(),
				null, null, false, OutcomeStatus.NEEDS_CLARIFICATION, null, null);

		EvaluationMetrics metrics = EvaluationMetrics.compute(List.of(clarified, unexpected));

		assertThat(metrics.decisions().clarificationSuccessRate()).isEqualTo(1.0);
		assertThat(metrics.decisions().unexpectedClarificationCaseIds()).containsExactly("abbreviation");
		assertThat(metrics.filter().accuracy()).isEqualTo(0.5);
		assertThat(metrics.filter().failedCaseIds()).containsExactly("abbreviation");
	}

	private static CaseResult retrievalCase(
			String id,
			boolean knownGap,
			Integer firstRelevantRank,
			double recall,
			RetrievedChunkResult... chunks) {
		RetrievalResult retrieval = new RetrievalResult(List.of(chunks), true, firstRelevantRank, recall, 100, 5, null);
		return new CaseResult(id, CaseCategory.SIMPLE_FACT, "q", knownGap ? List.of("known-gap-x") : List.of(),
				knownGap, OutcomeStatus.ANSWERED, List.of(OutcomeStatus.ANSWERED), List.of(),
				null, null, null, null, retrieval, null);
	}

	private static RetrievedChunkResult chunk(int rank, boolean relevant, boolean unreadable, double score) {
		return new RetrievedChunkResult(rank, rank, "doc", 1, 1, score, relevant, unreadable);
	}

	private static CaseResult generationCase(
			String id,
			OutcomeStatus expected,
			List<String> keywords,
			GenerationResult generation) {
		return new CaseResult(id, CaseCategory.SIMPLE_FACT, "q", List.of(), false, expected, List.of(expected),
				keywords, null, null, null, null, null, generation);
	}

	private static GenerationResult generation(
			OutcomeStatus status,
			boolean correct,
			List<String> missingKeywords,
			AnswerSourceResult... sources) {
		return new GenerationResult(status, correct, "answer", List.of(sources), missingKeywords, List.of(), 1000, null);
	}

	private static AnswerSourceResult source(boolean exists, boolean relevant) {
		return new AnswerSourceResult("doc", 1, 1, "https://example.test", exists, relevant);
	}
}
