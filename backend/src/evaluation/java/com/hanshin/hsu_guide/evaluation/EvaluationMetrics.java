package com.hanshin.hsu_guide.evaluation;

import com.hanshin.hsu_guide.evaluation.CaseResult.AnswerSourceResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.GenerationResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.RetrievalResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Aggregated metrics. A rate is null when no case qualifies for it.
 */
public record EvaluationMetrics(
		RetrievalMetrics retrieval,
		RetrievalMetrics retrievalExcludingKnownGaps,
		FilterMetrics filter,
		DecisionMetrics decisions,
		GenerationMetrics generation,
		ScoreDistribution scores,
		LatencyMetrics latency) {

	public static EvaluationMetrics compute(List<CaseResult> results) {
		boolean generated = results.stream().anyMatch(result -> result.generation() != null);
		return new EvaluationMetrics(
				RetrievalMetrics.compute(results),
				RetrievalMetrics.compute(results.stream().filter(result -> !result.knownGap()).toList()),
				FilterMetrics.compute(results),
				DecisionMetrics.compute(results),
				generated ? GenerationMetrics.compute(results) : null,
				ScoreDistribution.compute(results),
				LatencyMetrics.compute(results));
	}

	public record RetrievalMetrics(
			int evaluatedCases,
			Double hitAt1,
			Double hitAtK,
			Double mrr,
			Double recallAtK,
			int retrievedChunks,
			int unreadableChunks,
			Double unreadableChunkRate,
			List<String> missedCaseIds) {

		static RetrievalMetrics compute(List<CaseResult> results) {
			List<RetrievalResult> evaluated = new ArrayList<>();
			List<String> missed = new ArrayList<>();
			int retrievedChunks = 0;
			int unreadableChunks = 0;
			for (CaseResult result : results) {
				RetrievalResult retrieval = result.retrieval();
				if (retrieval == null) {
					continue;
				}
				retrievedChunks += retrieval.chunks().size();
				unreadableChunks += (int) retrieval.chunks().stream().filter(CaseResult.RetrievedChunkResult::unreadable).count();
				if (retrieval.hasExpectedSources()) {
					evaluated.add(retrieval);
					if (retrieval.firstRelevantRank() == null) {
						missed.add(result.id());
					}
				}
			}
			return new RetrievalMetrics(
					evaluated.size(),
					rate(evaluated, retrieval -> Objects.equals(retrieval.firstRelevantRank(), 1)),
					rate(evaluated, retrieval -> retrieval.firstRelevantRank() != null),
					mean(evaluated.stream()
							.map(retrieval -> retrieval.firstRelevantRank() == null ? 0.0 : 1.0 / retrieval.firstRelevantRank())
							.toList()),
					mean(evaluated.stream()
							.map(retrieval -> retrieval.groupRecall() == null ? 0.0 : retrieval.groupRecall())
							.toList()),
					retrievedChunks,
					unreadableChunks,
					retrievedChunks == 0 ? null : (double) unreadableChunks / retrievedChunks,
					missed);
		}
	}

	public record FilterMetrics(int evaluatedCases, int correctCases, Double accuracy, List<String> failedCaseIds) {

		static FilterMetrics compute(List<CaseResult> results) {
			List<CaseResult> evaluated = results.stream().filter(result -> result.criteriaCorrect() != null).toList();
			List<String> failed = evaluated.stream()
					.filter(result -> !result.criteriaCorrect())
					.map(CaseResult::id)
					.toList();
			int correct = evaluated.size() - failed.size();
			return new FilterMetrics(
					evaluated.size(),
					correct,
					evaluated.isEmpty() ? null : (double) correct / evaluated.size(),
					failed);
		}
	}

	/**
	 * Decisions that do not need the language model: clarification requests and filter conflicts.
	 * In full mode the chat status is used; in retrieval mode the deterministic prediction is used.
	 */
	public record DecisionMetrics(
			Double clarificationSuccessRate,
			Double filterConflictSuccessRate,
			List<String> unexpectedClarificationCaseIds) {

		static DecisionMetrics compute(List<CaseResult> results) {
			List<CaseResult> clarification = results.stream()
					.filter(result -> result.expectedStatus() == OutcomeStatus.NEEDS_CLARIFICATION)
					.toList();
			List<CaseResult> conflict = results.stream()
					.filter(result -> result.expectedStatus() == OutcomeStatus.FILTER_CONFLICT)
					.toList();
			List<String> unexpected = results.stream()
					.filter(result -> !result.acceptableStatuses().contains(OutcomeStatus.NEEDS_CLARIFICATION))
					.filter(result -> decidedStatus(result) == OutcomeStatus.NEEDS_CLARIFICATION)
					.map(CaseResult::id)
					.toList();
			return new DecisionMetrics(
					rate(clarification, result -> decidedStatus(result) == OutcomeStatus.NEEDS_CLARIFICATION),
					rate(conflict, result -> decidedStatus(result) == OutcomeStatus.FILTER_CONFLICT),
					unexpected);
		}

		private static OutcomeStatus decidedStatus(CaseResult result) {
			return result.generation() != null ? result.generation().status() : result.deterministicStatus();
		}
	}

	public record GenerationMetrics(
			int evaluatedCases,
			Double statusAccuracy,
			List<String> statusFailedCaseIds,
			Double keywordAccuracy,
			List<String> keywordFailedCaseIds,
			int returnedSources,
			int invalidSources,
			Double citationValidity,
			Double sourcePrecision,
			Double refusalSuccessRate,
			Double falseRefusalRate,
			List<String> forbiddenPhraseCaseIds,
			List<String> errorCaseIds,
			List<String> formatViolationCaseIds) {

		static GenerationMetrics compute(List<CaseResult> results) {
			List<CaseResult> evaluated = results.stream().filter(result -> result.generation() != null).toList();
			// A refusal the case explicitly accepts (e.g. prompt injection) is not a keyword miss.
			List<CaseResult> keywordCases = evaluated.stream()
					.filter(result -> result.expectedStatus() == OutcomeStatus.ANSWERED)
					.filter(result -> result.generation().status() != OutcomeStatus.ERROR)
					.filter(result -> !result.expectedKeywords().isEmpty())
					.filter(result -> result.generation().status() == OutcomeStatus.ANSWERED
							|| !result.generation().statusCorrect())
					.toList();
			List<AnswerSourceResult> sources = evaluated.stream()
					.flatMap(result -> result.generation().sources().stream())
					.toList();
			int invalidSources = (int) sources.stream().filter(source -> !source.exists()).count();
			List<Double> precisions = evaluated.stream()
					.map(CaseResult::generation)
					.filter(generation -> generation.status() == OutcomeStatus.ANSWERED)
					.filter(generation -> generation.sources().stream().anyMatch(source -> source.relevant() != null))
					.map(generation -> (double) generation.sources().stream()
							.filter(source -> Boolean.TRUE.equals(source.relevant())).count()
							/ generation.sources().size())
					.toList();
			List<CaseResult> refusals = evaluated.stream()
					.filter(result -> result.expectedStatus() == OutcomeStatus.INSUFFICIENT_EVIDENCE)
					.toList();
			List<CaseResult> answerable = evaluated.stream()
					.filter(result -> result.expectedStatus() == OutcomeStatus.ANSWERED)
					.filter(result -> !result.acceptableStatuses().contains(OutcomeStatus.INSUFFICIENT_EVIDENCE))
					.toList();

			return new GenerationMetrics(
					evaluated.size(),
					rate(evaluated, result -> result.generation().statusCorrect()),
					ids(evaluated, result -> !result.generation().statusCorrect()),
					rate(keywordCases, result -> result.generation().status() == OutcomeStatus.ANSWERED
							&& result.generation().missingKeywords().isEmpty()),
					ids(keywordCases, result -> result.generation().status() != OutcomeStatus.ANSWERED
							|| !result.generation().missingKeywords().isEmpty()),
					sources.size(),
					invalidSources,
					sources.isEmpty() ? null : (double) (sources.size() - invalidSources) / sources.size(),
					mean(precisions),
					rate(refusals, result -> result.generation().status() == OutcomeStatus.INSUFFICIENT_EVIDENCE),
					rate(answerable, result -> result.generation().status() == OutcomeStatus.INSUFFICIENT_EVIDENCE),
					ids(evaluated, result -> !result.generation().forbiddenPhrasesFound().isEmpty()),
					ids(evaluated, result -> result.generation().status() == OutcomeStatus.ERROR),
					ids(evaluated, result -> !result.generation().formatViolations().isEmpty()));
		}
	}

	/**
	 * Similarity scores that inform the relevance threshold: the score of the first relevant chunk
	 * for answerable cases, and the top score for cases whose answer is not in the documents.
	 */
	public record ScoreDistribution(Summary firstRelevantScores, Summary noAnswerTopScores) {

		static ScoreDistribution compute(List<CaseResult> results) {
			List<Double> relevant = results.stream()
					.map(CaseResult::retrieval)
					.filter(Objects::nonNull)
					.flatMap(retrieval -> retrieval.chunks().stream()
							.filter(CaseResult.RetrievedChunkResult::relevant)
							.limit(1))
					.map(CaseResult.RetrievedChunkResult::score)
					.toList();
			List<Double> noAnswer = results.stream()
					.filter(result -> result.category() == CaseCategory.NO_ANSWER)
					.map(CaseResult::retrieval)
					.filter(Objects::nonNull)
					.map(RetrievalResult::topScore)
					.filter(Objects::nonNull)
					.toList();
			return new ScoreDistribution(Summary.of(relevant), Summary.of(noAnswer));
		}
	}

	public record Summary(int count, Double min, Double median, Double max) {

		static Summary of(List<Double> values) {
			if (values.isEmpty()) {
				return new Summary(0, null, null, null);
			}
			List<Double> sorted = values.stream().sorted().toList();
			int size = sorted.size();
			double median = size % 2 == 1
					? sorted.get(size / 2)
					: (sorted.get(size / 2 - 1) + sorted.get(size / 2)) / 2.0;
			return new Summary(size, sorted.getFirst(), median, sorted.getLast());
		}
	}

	public record LatencyMetrics(
			Long embeddingP50Millis,
			Long embeddingP95Millis,
			Long searchP50Millis,
			Long searchP95Millis,
			Long chatP50Millis,
			Long chatP95Millis,
			Long chatMaxMillis) {

		static LatencyMetrics compute(List<CaseResult> results) {
			List<RetrievalResult> retrievals = results.stream()
					.map(CaseResult::retrieval)
					.filter(retrieval -> retrieval != null && retrieval.error() == null)
					.toList();
			List<Long> embedding = retrievals.stream().map(RetrievalResult::embeddingMillis).toList();
			List<Long> search = retrievals.stream().map(RetrievalResult::searchMillis).toList();
			List<Long> chat = results.stream()
					.map(CaseResult::generation)
					.filter(generation -> generation != null && generation.status() != OutcomeStatus.ERROR)
					.map(GenerationResult::latencyMillis)
					.toList();
			return new LatencyMetrics(
					EvaluationScoring.percentile(embedding, 50),
					EvaluationScoring.percentile(embedding, 95),
					EvaluationScoring.percentile(search, 50),
					EvaluationScoring.percentile(search, 95),
					EvaluationScoring.percentile(chat, 50),
					EvaluationScoring.percentile(chat, 95),
					chat.stream().max(Long::compare).orElse(null));
		}
	}

	private static <T> Double rate(List<T> values, Predicate<T> predicate) {
		if (values.isEmpty()) {
			return null;
		}
		return (double) values.stream().filter(predicate).count() / values.size();
	}

	private static Double mean(List<Double> values) {
		return values.isEmpty() ? null : values.stream().mapToDouble(Double::doubleValue).average().orElseThrow();
	}

	private static List<String> ids(List<CaseResult> results, Predicate<CaseResult> predicate) {
		return results.stream().filter(predicate).map(CaseResult::id).toList();
	}
}
