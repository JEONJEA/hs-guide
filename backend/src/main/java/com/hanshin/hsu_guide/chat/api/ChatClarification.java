package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.chat.application.ClarificationState;
import com.hanshin.hsu_guide.chat.application.FollowUp;
import com.hanshin.hsu_guide.chat.application.AttendanceAssistant;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Clarification state. The server returns it with {@code NEEDS_CLARIFICATION}; the client sends the
 * same object back, unchanged, with the student's answer as the next {@code question}.
 */
@Schema(description = "추가 질문 상태. NEEDS_CLARIFICATION 응답의 값을 다음 요청에 그대로 보낸다.")
public record ChatClarification(
		@NotBlank
		@Size(max = 2000)
		@Schema(example = "컴퓨터공학부 졸업요건 알려줘")
		String originalQuestion,

		@Schema(description = "아직 알 수 없는 조건 또는 링크 대상(linkTarget)", example = "[\"admissionYear\"]")
		@Size(max = 8) List<@NotBlank @Size(max = 100) String> missingFields,

		@Valid
		ChatFilters resolvedFilters,
		@Size(max = 8) List<@Valid Choice> choices) {

	public ChatClarification {
		missingFields = missingFields == null ? List.of() : List.copyOf(missingFields);
		choices = choices == null ? List.of() : List.copyOf(choices);
	}

	public ChatClarification(String originalQuestion, List<String> missingFields, ChatFilters resolvedFilters) {
		this(originalQuestion, missingFields, resolvedFilters, List.of());
	}

	public record Choice(@NotBlank @Size(max = 100) String label, @NotBlank @Size(max = 100) String value) {}

	public static ChatClarification from(ClarificationState state) {
		return state == null ? null : new ChatClarification(
				state.originalQuestion(),
				state.missingFields(),
				ChatFilters.from(state.resolvedFilters()),
				!state.choices().isEmpty() ? state.choices().stream().map(choice -> new Choice(choice.label(), choice.value())).toList()
				: state.missingFields().contains(AttendanceAssistant.WEEKLY_SESSIONS)
						? List.of(new Choice("주 1회", "주 1회"), new Choice("주 2회", "주 2회"),
								new Choice("수업시간이 서로 달라요", "수업시간이 서로 달라요"))
						: List.of());
	}

	public FollowUp toFollowUp() {
		return new FollowUp(
				originalQuestion,
				resolvedFilters == null ? null : resolvedFilters.toQueryFilters(), missingFields);
	}
}
