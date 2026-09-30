package com.hanshin.hsu_guide.evaluation;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.retrieval.QueryFilters;

import java.util.List;

public record EvaluationFilters(
		String department,
		Integer admissionYear,
		Integer academicYear,
		List<DocumentType> documentTypes) {

	public EvaluationFilters {
		documentTypes = documentTypes == null ? List.of() : List.copyOf(documentTypes);
	}

	public static EvaluationFilters empty() {
		return new EvaluationFilters(null, null, null, List.of());
	}

	public QueryFilters toQueryFilters() {
		return new QueryFilters(department, admissionYear, academicYear, documentTypes, null);
	}
}
