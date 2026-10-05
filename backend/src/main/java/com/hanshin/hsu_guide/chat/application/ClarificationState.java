package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.QueryFilters;

import java.util.List;

/**
 * Returned with {@link ChatStatus#NEEDS_CLARIFICATION}. A client sends it back unchanged together
 * with the student's answer to continue the original question.
 */
public record ClarificationState(String originalQuestion, List<String> missingFields, QueryFilters resolvedFilters,
		List<Choice> choices) {

	public ClarificationState {
		missingFields = List.copyOf(missingFields);
		choices = choices == null ? List.of() : List.copyOf(choices);
	}

	public ClarificationState(String originalQuestion, List<String> missingFields, QueryFilters resolvedFilters) {
		this(originalQuestion, missingFields, resolvedFilters, List.of());
	}

	public record Choice(String label, String value) {}
}
