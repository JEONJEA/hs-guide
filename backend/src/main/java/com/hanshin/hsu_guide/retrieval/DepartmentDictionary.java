package com.hanshin.hsu_guide.retrieval;

import java.text.Normalizer;
import java.util.Comparator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class DepartmentDictionary {

	private final Map<String, String> canonicalByNormalizedName;
	private final List<String> namesByLength;

	public DepartmentDictionary(List<String> departments) {
		this(departments, Map.of());
	}

	/**
	 * @param aliasesByDepartment student abbreviations and former names for each canonical department,
	 *                            e.g. "컴퓨터공학부" to ["컴공", "컴퓨터공학과"]
	 */
	public DepartmentDictionary(List<String> departments, Map<String, List<String>> aliasesByDepartment) {
		Map<String, String> names = new LinkedHashMap<>();
		for (String department : departments) {
			String canonical = department.trim().replaceAll("\\s+", " ");
			names.putIfAbsent(normalize(canonical), canonical);
		}
		Map<String, String> canonicalNames = Map.copyOf(names);
		aliasesByDepartment.forEach((department, aliases) -> {
			String canonical = canonicalNames.get(normalize(department));
			if (canonical == null) {
				throw new IllegalArgumentException("Department alias target is not a known department: " + department);
			}
			for (String alias : aliases) {
				String previous = names.putIfAbsent(normalize(alias), canonical);
				if (previous != null && !previous.equals(canonical)) {
					throw new IllegalArgumentException(
							"Department alias '" + alias + "' already refers to " + previous + ".");
				}
			}
		});
		this.canonicalByNormalizedName = Map.copyOf(names);
		this.namesByLength = names.keySet().stream()
				.sorted(Comparator.comparingInt(String::length).reversed())
				.toList();
	}

	public String canonicalize(String department) {
		if (department == null || department.isBlank()) {
			return null;
		}
		String normalized = normalize(department);
		return canonicalByNormalizedName.getOrDefault(
				normalized,
				department.trim().replaceAll("\\s+", " "));
	}

	/** The canonical name and aliases of a canonical department, normalized as for matching. */
	public List<String> namesOf(String canonicalDepartment) {
		return canonicalByNormalizedName.entrySet().stream()
				.filter(entry -> entry.getValue().equals(canonicalDepartment))
				.map(Map.Entry::getKey)
				.sorted()
				.toList();
	}

	public List<String> findMentionedIn(String question) {
		String normalizedQuestion = normalize(question);
		List<Mention> selected = new ArrayList<>();
		for (String name : namesByLength) {
			int fromIndex = 0;
			while (fromIndex < normalizedQuestion.length()) {
				int start = normalizedQuestion.indexOf(name, fromIndex);
				if (start < 0) {
					break;
				}
				int end = start + name.length();
				boolean overlapsLongerMatch = selected.stream()
						.anyMatch(mention -> mention.start() < end && start < mention.end());
				if (!overlapsLongerMatch) {
					selected.add(new Mention(start, end, canonicalByNormalizedName.get(name)));
				}
				fromIndex = start + 1;
			}
		}
		return selected.stream()
				.sorted(Comparator.comparingInt(Mention::start))
				.map(Mention::canonicalName)
				.distinct()
				.toList();
	}

	/** Ignores case, spaces and the separators students type between "AI" and "SW" (·, •, ., - …). */
	private static String normalize(String value) {
		return Normalizer.normalize(value, Normalizer.Form.NFKC)
				.toLowerCase(Locale.ROOT)
				.replaceAll("[\\s·ㆍ•∙⦁‧._-]+", "");
	}

	private record Mention(int start, int end, String canonicalName) {
	}
}
