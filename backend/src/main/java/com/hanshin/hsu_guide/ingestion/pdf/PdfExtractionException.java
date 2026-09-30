package com.hanshin.hsu_guide.ingestion.pdf;

public class PdfExtractionException extends RuntimeException {

	private final PdfExtractionFailure failure;

	public PdfExtractionException(PdfExtractionFailure failure, String message) {
		super(message);
		this.failure = failure;
	}

	public PdfExtractionException(PdfExtractionFailure failure, String message, Throwable cause) {
		super(message, cause);
		this.failure = failure;
	}

	public PdfExtractionFailure failure() {
		return failure;
	}
}
