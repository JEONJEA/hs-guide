package com.hanshin.hsu_guide.ingestion.pdf;

public enum PdfExtractionFailure {
	ENCRYPTED,
	CORRUPTED,
	NO_TEXT,
	/** Text exists but is not readable Korean, e.g. fonts embedded without a Unicode mapping. */
	UNREADABLE_TEXT
}
