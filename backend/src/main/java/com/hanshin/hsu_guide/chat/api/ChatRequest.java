package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.retrieval.QueryFilters;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(
		@NotBlank @Size(max = 2000) String question,
		@Valid ChatFilters filters) {

	public QueryFilters toQueryFilters() {
		return filters == null ? QueryFilters.empty() : filters.toQueryFilters();
	}
}
