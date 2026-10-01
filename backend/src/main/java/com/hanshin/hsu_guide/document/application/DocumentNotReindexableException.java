package com.hanshin.hsu_guide.document.application;

public class DocumentNotReindexableException extends RuntimeException {

	public DocumentNotReindexableException() {
		super("검색 가능(READY) 상태의 문서만 재색인할 수 있습니다. 실패하거나 중단된 문서는 재처리를 사용해 주세요.");
	}
}
