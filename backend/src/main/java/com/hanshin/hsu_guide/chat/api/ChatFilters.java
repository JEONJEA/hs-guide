package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.retrieval.QueryFilters;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ChatFilters(
		@Size(max = 200) String department,
		@Min(1900) @Max(2200) Integer admissionYear,
		@Min(1900) @Max(2200) Integer academicYear,
		List<DocumentType> documentTypes) {

	public ChatFilters {
		documentTypes = documentTypes == null ? List.of() : List.copyOf(documentTypes);
	}

	public QueryFilters toQueryFilters() {
		return new QueryFilters(department, admissionYear, academicYear, documentTypes, null);
	}

	public static ChatFilters from(QueryFilters filters) {
		return new ChatFilters(
				filters.department(),
				filters.admissionYear(),
				filters.academicYear(),
				filters.documentTypes());
	}
}
