package com.hanshin.hsu_guide.document.application;

public class DuplicateDocumentException extends RuntimeException {

	public DuplicateDocumentException() {
		super("동일한 내용의 PDF가 이미 등록되어 있습니다.");
	}
}
