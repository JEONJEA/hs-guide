package com.hanshin.hsu_guide.chat.application;

public class InvalidAnswerDraftException extends RuntimeException {

	public InvalidAnswerDraftException() {
		super("답변 모델이 유효한 구조화 결과를 반환하지 않았습니다.");
	}

	public InvalidAnswerDraftException(Throwable cause) {
		super("답변 모델이 유효한 구조화 결과를 반환하지 않았습니다.", cause);
	}
}
