package com.hanshin.hsu_guide.chat.application;

import java.util.List;

public record ChatOutcome(
		String answer,
		ChatStatus status,
		List<AnswerSource> sources,
		RetrievalSummary retrieval) {

	public ChatOutcome {
		sources = List.copyOf(sources);
	}
}
