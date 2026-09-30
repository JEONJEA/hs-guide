package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.document.domain.DocumentType;

import java.time.LocalDate;
import java.util.List;

public record QueryFilters(
		String department,
		Integer admissionYear,
		Integer academicYear,
		List<DocumentType> documentTypes,
		LocalDate referenceDate) {

	public QueryFilters {
		documentTypes = documentTypes == null ? List.of() : List.copyOf(documentTypes);
	}

	public static QueryFilters empty() {
		return new QueryFilters(null, null, null, List.of(), null);
	}
}
