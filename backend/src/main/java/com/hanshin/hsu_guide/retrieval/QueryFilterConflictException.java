package com.hanshin.hsu_guide.retrieval;

public class QueryFilterConflictException extends RuntimeException {

	private final String field;

	public QueryFilterConflictException(String field) {
		super("명시한 필터와 질문에서 추출한 " + field + " 조건이 서로 다릅니다.");
		this.field = field;
	}

	public QueryFilterConflictException(String field, String message) {
		super(message);
		this.field = field;
	}

	public String field() {
		return field;
	}
}
