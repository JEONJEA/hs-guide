package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.QueryFilters;

/**
 * The clarification state a client echoes back with the student's answer. The server keeps no
 * conversation memory; everything needed to continue the original question travels in this value.
 */
public record FollowUp(String originalQuestion, QueryFilters resolvedFilters) {

	public FollowUp {
		if (originalQuestion == null || originalQuestion.isBlank()) {
			throw new IllegalArgumentException("originalQuestion must not be blank.");
		}
		resolvedFilters = resolvedFilters == null ? QueryFilters.empty() : resolvedFilters;
	}
}
