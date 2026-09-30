package com.hanshin.hsu_guide.document.application;

public record InspectedPdf(String originalFileName, String sha256, byte[] content) {

	public InspectedPdf {
		content = content.clone();
	}

	@Override
	public byte[] content() {
		return content.clone();
	}
}
