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
		OffsetDateTime createdAt) {
}
