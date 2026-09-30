package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.chat.application.ChatOutcome;
import com.hanshin.hsu_guide.chat.application.ChatStatus;

import java.util.List;

public record ChatResponse(
		String answer,
		ChatStatus status,
		List<ChatSourceResponse> sources,
		RetrievalSummaryResponse retrieval) {

	public static ChatResponse from(ChatOutcome outcome) {
		return new ChatResponse(
				outcome.answer(),
				outcome.status(),
				outcome.sources().stream().map(ChatSourceResponse::from).toList(),
				RetrievalSummaryResponse.from(outcome.retrieval()));
	}
}
