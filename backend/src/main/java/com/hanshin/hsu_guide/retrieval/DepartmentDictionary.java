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
		Map<String, String> names = new LinkedHashMap<>();
		for (String department : departments) {
			String canonical = department.trim().replaceAll("\\s+", " ");
			names.putIfAbsent(normalize(canonical), canonical);
		}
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

	private static String normalize(String value) {
		return Normalizer.normalize(value, Normalizer.Form.NFKC)
				.toLowerCase(Locale.ROOT)
				.replaceAll("[\\s·ㆍ._-]+", "");
	}

	private record Mention(int start, int end, String canonicalName) {
	}
}
