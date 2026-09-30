package com.hanshin.hsu_guide.retrieval;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.List;

@Validated
@ConfigurationProperties(prefix = "hsu.retrieval")
public record RetrievalProperties(
		@Min(1) @Max(100) int topK,
		@DecimalMin("-1.0") @DecimalMax("1.0") double minScore,
		@NotEmpty List<String> departments) {

	public RetrievalProperties {
		departments = departments == null ? List.of() : departments.stream()
				.filter(value -> value != null && !value.isBlank())
				.map(String::trim)
				.distinct()
				.toList();
	}
}
