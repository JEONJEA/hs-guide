package com.hanshin.hsu_guide.evaluation;

import java.util.List;

public record CaseResult(
		String id,
		CaseCategory category,
		String question,
		List<String> tags,
		boolean knownGap,
		OutcomeStatus expectedStatus,
		List<OutcomeStatus> acceptableStatuses,
		List<String> expectedKeywords,
		ResolvedCriteria criteria,
		String criteriaError,
		Boolean criteriaCorrect,
		OutcomeStatus deterministicStatus,
		RetrievalResult retrieval,
		GenerationResult generation) {

	public CaseResult {
		tags = List.copyOf(tags);
		acceptableStatuses = List.copyOf(acceptableStatuses);
		expectedKeywords = List.copyOf(expectedKeywords);
	}

	public record ResolvedCriteria(
			String department,
			Integer admissionYear,
			Integer academicYear,
			List<String> documentTypes,
			String referenceDate) {
	}

	/**
	 * Retrieval outcome for one case. {@code groupRecall} and {@code firstRelevantRank} are null when
	 * the case has no expected sources.
	 */
	public record RetrievalResult(
			List<RetrievedChunkResult> chunks,
			boolean hasExpectedSources,
			Integer firstRelevantRank,
			Double groupRecall,
			long embeddingMillis,
			long searchMillis,
			String error) {

		public RetrievalResult {
			chunks = chunks == null ? List.of() : List.copyOf(chunks);
		}

		public Double topScore() {
			return chunks.isEmpty() ? null : chunks.getFirst().score();
		}
	}

	public record RetrievedChunkResult(
			int rank,
			long chunkId,
			String document,
			int pageStart,
			int pageEnd,
			double score,
			boolean relevant,
			boolean unreadable) {
	}

	public record GenerationResult(
			OutcomeStatus status,
			boolean statusCorrect,
			String answer,
			List<AnswerSourceResult> sources,
			List<String> missingKeywords,
			List<String> forbiddenPhrasesFound,
			long latencyMillis,
			String error,
			List<FactCheck> factChecks,
			com.hanshin.hsu_guide.chat.application.ChatMetrics metrics,
			List<String> formatViolations) {

		public GenerationResult(OutcomeStatus status, boolean statusCorrect, String answer, List<AnswerSourceResult> sources,
				List<String> missingKeywords, List<String> forbiddenPhrasesFound, long latencyMillis, String error) {
			this(status, statusCorrect, answer, sources, missingKeywords, forbiddenPhrasesFound, latencyMillis, error, List.of(), null, List.of());
		}

		public GenerationResult {
			factChecks = factChecks == null ? List.of() : List.copyOf(factChecks);
			formatViolations = formatViolations == null ? List.of() : List.copyOf(formatViolations);
			sources = sources == null ? List.of() : List.copyOf(sources);
			missingKeywords = missingKeywords == null ? List.of() : List.copyOf(missingKeywords);
			forbiddenPhrasesFound = forbiddenPhrasesFound == null ? List.of() : List.copyOf(forbiddenPhrasesFound);
		}
	}

	public record FactCheck(String label, boolean passed) {}

	/**
	 * A source returned by the chat API. {@code exists} checks that the document and page range are
	 * real; {@code relevant} is null when the case declares no expected sources.
	 */
	public record AnswerSourceResult(
			String document,
			int pageStart,
			int pageEnd,
			String sourceUrl,
			boolean exists,
			Boolean relevant) {
	}
}
