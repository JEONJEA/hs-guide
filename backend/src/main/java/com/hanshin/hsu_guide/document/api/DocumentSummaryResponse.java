package com.hanshin.hsu_guide.document.api;

import com.hanshin.hsu_guide.document.domain.DocumentStatus;
import com.hanshin.hsu_guide.document.domain.DocumentSummary;
import com.hanshin.hsu_guide.document.domain.DocumentType;

import java.time.OffsetDateTime;

public record DocumentSummaryResponse(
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

	public static DocumentSummaryResponse from(DocumentSummary document) {
		return new DocumentSummaryResponse(
				document.id(),
				document.title(),
				document.documentType(),
				document.category(),
				document.department(),
				document.academicYear(),
				document.status(),
				document.chunkCount(),
				document.sourceUrl(),
				document.createdAt(), document.originalFileName(), document.admissionYearFrom(), document.admissionYearTo(),
				document.effectiveFrom(), document.effectiveTo(), document.revision(), document.failureReason(), document.retryable());
	}
}
