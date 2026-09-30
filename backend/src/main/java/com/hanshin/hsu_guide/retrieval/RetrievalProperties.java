package com.hanshin.hsu_guide.retrieval;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Validated
@ConfigurationProperties(prefix = "hsu.retrieval")
public record RetrievalProperties(
		@Min(1) @Max(100) int topK,
		@DecimalMin("-1.0") @DecimalMax("1.0") double minScore,
		@NotEmpty List<String> departments,
		List<DepartmentAliases> departmentAliases) {

	public RetrievalProperties {
		departments = departments == null ? List.of() : departments.stream()
				.filter(value -> value != null && !value.isBlank())
				.map(String::trim)
				.distinct()
				.toList();
		departmentAliases = departmentAliases == null ? List.of() : List.copyOf(departmentAliases);
	}

	public Map<String, List<String>> aliasesByDepartment() {
		Map<String, List<String>> aliases = new LinkedHashMap<>();
		for (DepartmentAliases entry : departmentAliases) {
			aliases.computeIfAbsent(entry.department(), department -> new ArrayList<>()).addAll(entry.aliases());
		}
		return aliases;
	}

	/** Names students use for a department, e.g. 컴퓨터공학부: [컴공, 컴퓨터공학과]. */
	public record DepartmentAliases(String department, List<String> aliases) {

		public DepartmentAliases {
			aliases = aliases == null ? List.of() : List.copyOf(aliases);
		}
	}
}
