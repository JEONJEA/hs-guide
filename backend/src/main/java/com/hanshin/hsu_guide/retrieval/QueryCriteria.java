package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.document.domain.DocumentType;

import java.time.LocalDate;
import java.util.List;

public record QueryCriteria(
		String department,
		Integer admissionYear,
		Integer academicYear,
		List<DocumentType> documentTypes,
		LocalDate referenceDate) {

	public QueryCriteria {
		department = normalize(department);
		documentTypes = documentTypes == null ? List.of() : List.copyOf(documentTypes);
		validateYear("admissionYear", admissionYear);
		validateYear("academicYear", academicYear);
	}

	private static String normalize(String value) {
		if (value == null || value.isBlank()) {
			return null;
		}
		return value.trim().replaceAll("\\s+", " ");
	}

	private static void validateYear(String field, Integer year) {
		if (year != null && (year < 1900 || year > 2200)) {
			throw new IllegalArgumentException(field + " must be between 1900 and 2200.");
		}
	}
}
