package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.chat.application.ChatService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Chat", description = "한신대학교 공식 문서 기반 질문과 검증된 출처")
@RestController
@RequestMapping("/api/chat")
public class ChatController {

	private final ChatService chatService;

	public ChatController(ChatService chatService) {
		this.chatService = chatService;
	}

	@Operation(
			summary = "공식 문서 기반 질문",
			description = "공식 홈페이지 링크만 요청하면 등록된 links를 반환하며 embedding·답변 모델을 호출하지 않습니다. "
					+ "내용 질문은 metadata-filtered pgvector 검색 결과만 사용해 답변하고 서버에서 검증한 문서명, 페이지와 공식 URL을 반환합니다. "
					+ "NEEDS_CLARIFICATION 응답의 clarification 값을 다음 요청에 그대로 보내면 학생의 답변(예: \"21학번이요\")을 원래 질문에 이어 처리합니다.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "답변, 근거 부족 또는 추가 정보 요청"),
			@ApiResponse(responseCode = "400", description = "요청 검증 실패 또는 질문과 명시 필터 충돌"),
			@ApiResponse(responseCode = "503", description = "embedding, 답변 모델 또는 데이터베이스 일시 장애")
	})
	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ChatResponse chat(@Valid @RequestBody ChatRequest request) {
		return ChatResponse.from(chatService.answer(request.question(), request.toQueryFilters(), request.toFollowUp()));
	}
}
