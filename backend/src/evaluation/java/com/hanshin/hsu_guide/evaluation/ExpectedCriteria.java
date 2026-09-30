package com.hanshin.hsu_guide.evaluation;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.retrieval.QueryCriteria;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

/**
 * Resolver output a case expects. Every field is compared, so an omitted field means the
 * resolver must leave it empty.
 */
public record ExpectedCriteria(
		String department,
		Integer admissionYear,
		Integer academicYear,
		List<DocumentType> documentTypes) {

	public ExpectedCriteria {
		documentTypes = documentTypes == null ? List.of() : List.copyOf(documentTypes);
	}

	public boolean matches(QueryCriteria actual) {
		return Objects.equals(department, actual.department())
				&& Objects.equals(admissionYear, actual.admissionYear())
				&& Objects.equals(academicYear, actual.academicYear())
				&& new HashSet<>(documentTypes).equals(new HashSet<>(actual.documentTypes()));
	}
}
