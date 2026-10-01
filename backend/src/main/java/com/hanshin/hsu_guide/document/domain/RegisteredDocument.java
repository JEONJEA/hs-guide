package com.hanshin.hsu_guide.document.domain;

import java.time.OffsetDateTime;

public record RegisteredDocument(
		long id,
		String title,
		DocumentStatus status,
		Integer pageCount,
		long chunkCount,
		OffsetDateTime createdAt,
		long processingAttempt) {
	public RegisteredDocument(long id, String title, DocumentStatus status, Integer pageCount,
			long chunkCount, OffsetDateTime createdAt) {
		this(id, title, status, pageCount, chunkCount, createdAt, 1);
	}
}
