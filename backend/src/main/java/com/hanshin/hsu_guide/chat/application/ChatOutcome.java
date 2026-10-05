package com.hanshin.hsu_guide.chat.application;

import java.util.List;

/**
 * @param clarification present only when {@code status} is {@link ChatStatus#NEEDS_CLARIFICATION}
 */
public record ChatOutcome(
		String answer,
		ChatStatus status,
		List<AnswerSource> sources,
		RetrievalSummary retrieval,
		ClarificationState clarification,
		ChatMetrics metrics,
		List<AnswerLink> links) {

	public ChatOutcome {
		sources = List.copyOf(sources);
		links = links == null ? List.of() : List.copyOf(links);
	}

	public ChatOutcome(String answer, ChatStatus status, List<AnswerSource> sources, RetrievalSummary retrieval,
			ClarificationState clarification, ChatMetrics metrics) {
		this(answer, status, sources, retrieval, clarification, metrics, List.of());
	}

	public ChatOutcome withLinks(List<AnswerLink> officialLinks) {
		return new ChatOutcome(answer, status, sources, retrieval, clarification, metrics, officialLinks);
	}

	public ChatOutcome(String answer, ChatStatus status, List<AnswerSource> sources, RetrievalSummary retrieval) {
		this(answer, status, sources, retrieval, null, null);
	}

	public ChatOutcome(String answer, ChatStatus status, List<AnswerSource> sources, RetrievalSummary retrieval, ClarificationState clarification) {
		this(answer, status, sources, retrieval, clarification, null);
	}
}
