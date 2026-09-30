package com.hanshin.hsu_guide.document.application;

public class DocumentEmbeddingUnavailableException extends RuntimeException {

	private static final String SAFE_MESSAGE = "문서 embedding 서비스를 일시적으로 사용할 수 없습니다.";

	public DocumentEmbeddingUnavailableException(Throwable cause) {
		super(SAFE_MESSAGE, cause);
	}
}
