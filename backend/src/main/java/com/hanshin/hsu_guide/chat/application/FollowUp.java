package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.QueryFilters;
import java.util.List;

/**
 * The clarification state a client echoes back with the student's answer. The server keeps no
 * conversation memory; everything needed to continue the original question travels in this value.
 */
public record FollowUp(String originalQuestion, QueryFilters resolvedFilters, List<String> missingFields) {

	public FollowUp {
		if (originalQuestion == null || originalQuestion.isBlank()) {
			throw new IllegalArgumentException("originalQuestion must not be blank.");
		}
		// Preserve absence so legacy requests can recover conditions from the original question.
		missingFields = missingFields == null ? List.of() : List.copyOf(missingFields);
	}

	public FollowUp(String originalQuestion, QueryFilters resolvedFilters) {
		this(originalQuestion, resolvedFilters, List.of());
	}
}
