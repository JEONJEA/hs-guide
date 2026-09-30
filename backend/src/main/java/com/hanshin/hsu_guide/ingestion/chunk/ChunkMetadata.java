package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.document.domain.DocumentType;

import java.time.LocalDate;

public record ChunkMetadata(
		DocumentType documentType,
		String category,
		String department,
		Integer academicYear,
		Integer admissionYearFrom,
		Integer admissionYearTo,
		LocalDate effectiveFrom,
		LocalDate effectiveTo,
		String revision,
		String sourceUrl) {

	public ChunkMetadata withAdmissionYears(Integer from, Integer to) {
		return new ChunkMetadata(
				documentType,
				category,
				department,
				academicYear,
				from,
				to,
				effectiveFrom,
				effectiveTo,
				revision,
				sourceUrl);
	}
}
