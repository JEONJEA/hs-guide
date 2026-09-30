package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.chat.application.FollowUp;
import com.hanshin.hsu_guide.retrieval.QueryFilters;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(
		@NotBlank @Size(max = 2000) String question,
		@Valid ChatFilters filters,
		@Valid
		@Schema(description = "추가 질문에 답하는 경우 직전 NEEDS_CLARIFICATION 응답의 clarification 값")
		ChatClarification clarification) {

	public QueryFilters toQueryFilters() {
		return filters == null ? QueryFilters.empty() : filters.toQueryFilters();
	}

	public FollowUp toFollowUp() {
		return clarification == null ? null : clarification.toFollowUp();
	}
}
