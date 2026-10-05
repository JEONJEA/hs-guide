package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.chat.application.ChatOutcome;
import com.hanshin.hsu_guide.chat.application.ChatStatus;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record ChatResponse(
		String answer,
		ChatStatus status,
		List<ChatSourceResponse> sources,
		RetrievalSummaryResponse retrieval,
		@Schema(description = "status가 NEEDS_CLARIFICATION일 때만 값이 있다", nullable = true)
		ChatClarification clarification,
		@Schema(description = "등록된 공식 바로가기. PDF 답변 근거인 sources와 별도다.")
		List<ChatLinkResponse> links) {

	public static ChatResponse from(ChatOutcome outcome) {
		return new ChatResponse(
				outcome.answer(),
				outcome.status(),
				outcome.sources().stream().map(ChatSourceResponse::from).toList(),
				RetrievalSummaryResponse.from(outcome.retrieval()),
				ChatClarification.from(outcome.clarification()),
				outcome.links().stream().map(ChatLinkResponse::from).toList());
	}
}
