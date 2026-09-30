package com.hanshin.hsu_guide.document.application;

public class PdfTextUnavailableException extends RuntimeException {

	private static final String SAFE_MESSAGE = "PDF에서 검색 가능한 텍스트를 추출할 수 없습니다.";

	public PdfTextUnavailableException() {
		super(SAFE_MESSAGE);
	}

	public PdfTextUnavailableException(Throwable cause) {
		super(SAFE_MESSAGE, cause);
	}
}
