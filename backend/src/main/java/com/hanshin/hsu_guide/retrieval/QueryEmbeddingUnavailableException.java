package com.hanshin.hsu_guide.retrieval;

public class QueryEmbeddingUnavailableException extends RuntimeException {

	public QueryEmbeddingUnavailableException() {
		super("질문 embedding 서비스를 일시적으로 사용할 수 없습니다.");
	}

	public QueryEmbeddingUnavailableException(Throwable cause) {
		super("질문 embedding 서비스를 일시적으로 사용할 수 없습니다.", cause);
	}
}
