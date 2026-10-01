package com.hanshin.hsu_guide.document.domain;

import java.time.OffsetDateTime;

public record DocumentSummary(
		long id,
		String title,
		DocumentType documentType,
		String category,
		String department,
		Integer academicYear,
		DocumentStatus status,
		long chunkCount,
		String sourceUrl,
		OffsetDateTime createdAt,
		String originalFileName,
		Integer admissionYearFrom,
		Integer admissionYearTo,
		java.time.LocalDate effectiveFrom,
		java.time.LocalDate effectiveTo,
		String revision,
		String failureReason,
		boolean retryable) {
	public DocumentSummary(long id, String title, DocumentType documentType, String category, String department,
			Integer academicYear, DocumentStatus status, long chunkCount, String sourceUrl, OffsetDateTime createdAt) {
		this(id, title, documentType, category, department, academicYear, status, chunkCount, sourceUrl, createdAt,
				null, null, null, null, null, null, null, false);
	}
}
