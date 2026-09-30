package com.hanshin.hsu_guide.ingestion.embedding;

public class EmbeddingFailureException extends RuntimeException {

	private static final String SAFE_MESSAGE = "문서 embedding을 생성할 수 없습니다.";

	public EmbeddingFailureException() {
		super(SAFE_MESSAGE);
	}

	public EmbeddingFailureException(Throwable cause) {
		super(SAFE_MESSAGE, cause);
	}
}
