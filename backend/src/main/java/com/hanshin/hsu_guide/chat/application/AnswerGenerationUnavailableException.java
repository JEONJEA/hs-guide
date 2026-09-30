package com.hanshin.hsu_guide.chat.application;

public class AnswerGenerationUnavailableException extends RuntimeException {

	public AnswerGenerationUnavailableException(Throwable cause) {
		super("답변 생성 서비스를 일시적으로 사용할 수 없습니다.", cause);
	}
}
