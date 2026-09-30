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
		String followUpAnswer) {

	public EvaluationCase {
		filters = filters == null ? EvaluationFilters.empty() : filters;
		alsoAcceptable = alsoAcceptable == null ? List.of() : List.copyOf(alsoAcceptable);
		expectedSources = expectedSources == null ? List.of() : List.copyOf(expectedSources);
		expectedKeywords = expectedKeywords == null ? List.of() : List.copyOf(expectedKeywords);
		forbiddenPhrases = forbiddenPhrases == null ? List.of() : List.copyOf(forbiddenPhrases);
		tags = tags == null ? List.of() : List.copyOf(tags);
		followUpAnswer = followUpAnswer == null || followUpAnswer.isBlank() ? null : followUpAnswer;
	}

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
