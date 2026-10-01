package com.hanshin.hsu_guide.evaluation;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record EvaluationCase(
		String id,
		CaseCategory category,
		String question,
		EvaluationFilters filters,
		ExpectedCriteria expectedCriteria,
		OutcomeStatus expectedStatus,
		List<OutcomeStatus> alsoAcceptable,
		List<ExpectedSource> expectedSources,
		List<String> expectedKeywords,
		List<String> forbiddenPhrases,
		List<String> tags,
		String notes,
		String followUpAnswer,
		List<String> followUpAnswers,
		List<ExpectedFact> expectedFacts,
		List<String> forbiddenAnswerPatterns) {

	public EvaluationCase {
		filters = filters == null ? EvaluationFilters.empty() : filters;
		alsoAcceptable = alsoAcceptable == null ? List.of() : List.copyOf(alsoAcceptable);
		expectedSources = expectedSources == null ? List.of() : List.copyOf(expectedSources);
		expectedKeywords = expectedKeywords == null ? List.of() : List.copyOf(expectedKeywords);
		forbiddenPhrases = forbiddenPhrases == null ? List.of() : List.copyOf(forbiddenPhrases);
		tags = tags == null ? List.of() : List.copyOf(tags);
		followUpAnswer = followUpAnswer == null || followUpAnswer.isBlank() ? null : followUpAnswer;
		followUpAnswers = followUpAnswers == null ? List.of() : List.copyOf(followUpAnswers);
		expectedFacts = expectedFacts == null ? List.of() : List.copyOf(expectedFacts);
		// Answer-format rules (e.g. copied "소속:" field lines), reported apart from forbidden phrases.
		forbiddenAnswerPatterns = forbiddenAnswerPatterns == null ? List.of() : List.copyOf(forbiddenAnswerPatterns);
		forbiddenAnswerPatterns.forEach(java.util.regex.Pattern::compile);
		if (followUpAnswer != null && !followUpAnswers.isEmpty()) throw new IllegalArgumentException("Use one follow-up field.");
		if (followUpAnswers.stream().anyMatch(String::isBlank)) throw new IllegalArgumentException("Follow-up answers must not be blank.");
	}

	public List<String> turns() { return followUpAnswer == null ? followUpAnswers : List.of(followUpAnswer); }

	public Set<OutcomeStatus> acceptableStatuses() {
		Set<OutcomeStatus> statuses = new LinkedHashSet<>();
		statuses.add(expectedStatus);
		statuses.addAll(alsoAcceptable);
		return statuses;
	}

	public boolean knownGap() {
		return tags.stream().anyMatch(tag -> tag.startsWith("known-gap"));
	}
}
