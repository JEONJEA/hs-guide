package com.hanshin.hsu_guide.document.domain;

import java.time.LocalDate;

public record DocumentCreateCommand(
		String title,
		String originalFileName,
		DocumentType documentType,
		String category,
		String department,
		Integer academicYear,
		Integer admissionYearFrom,
		Integer admissionYearTo,
		LocalDate effectiveFrom,
		LocalDate effectiveTo,
		String revision,
		String sourceUrl,
		String fileHash) {
}
