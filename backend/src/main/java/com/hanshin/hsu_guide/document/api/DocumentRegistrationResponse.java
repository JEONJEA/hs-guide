package com.hanshin.hsu_guide.document.api;

import com.hanshin.hsu_guide.document.domain.DocumentStatus;
import com.hanshin.hsu_guide.document.domain.RegisteredDocument;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.OffsetDateTime;

public record DocumentRegistrationResponse(
		@Schema(example = "1") long id,
		@Schema(example = "2026학년도 학사편람") String title,
		@Schema(example = "PROCESSING") DocumentStatus status,
		@Schema(nullable = true) Integer pageCount,
		@Schema(example = "0") long chunkCount,
		OffsetDateTime createdAt) {

	public static DocumentRegistrationResponse from(RegisteredDocument document) {
		return new DocumentRegistrationResponse(
				document.id(),
				document.title(),
				document.status(),
				document.pageCount(),
				document.chunkCount(),
				document.createdAt());
	}
}
