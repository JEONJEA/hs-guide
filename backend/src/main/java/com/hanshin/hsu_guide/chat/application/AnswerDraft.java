package com.hanshin.hsu_guide.chat.application;

import java.util.List;

public record AnswerDraft(
		AnswerDecision decision,
		String answer,
		List<String> citedSourceIds) {

	public AnswerDraft {
		citedSourceIds = citedSourceIds == null ? List.of() : List.copyOf(citedSourceIds);
	}
}
