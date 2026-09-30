package com.hanshin.hsu_guide.document.application;

public class DocumentFailurePersistenceException extends RuntimeException {

	private final long documentId;

	public DocumentFailurePersistenceException(long documentId, Throwable cause) {
		super("문서 실패 상태를 저장할 수 없습니다.", cause);
		this.documentId = documentId;
	}

	public long documentId() {
		return documentId;
	}
}
