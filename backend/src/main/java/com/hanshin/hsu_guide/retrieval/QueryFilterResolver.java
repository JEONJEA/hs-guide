package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.document.domain.DocumentType;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;

public final class QueryFilterResolver {

	// Question keywords become a hard document-type filter only for graduation credit tables, whose
	// admission-year tables must not be mixed with other documents. Other topics ("장학금", "복수전공",
	// "규정", ...) are answered by several document types, so filtering on them hid valid answers in the
	// evaluation baseline (docs/evaluation/README.md). Explicit filters.documentTypes still filter.
	//
	// A graduation-credit question mentions 졸업 together with 학점 ("졸업하려면 이수학점이 몇이야"),
	// or uses the table term 전공학점. 졸업 alone ("졸업예정증명서", "졸업논문") or 이수학점 alone
	// ("부전공 이수학점") is not enough. General 졸업요건 and the excluded policy topics also need guides.
	private static final String GRADUATION = "졸업";
	private static final List<String> GRADUATION_COMPANION_WORDS = List.of("학점");
	private static final String MAJOR_CREDITS = "전공학점";
	private static final List<String> OTHER_GRADUATION_TOPICS = List.of(
			"부전공", "다전공", "마이크로전공", "융합전공", "논문", "인증", "시험", "봉사", "증명", "신청", "장학");

	private final DepartmentDictionary departmentDictionary;

	public QueryFilterResolver(DepartmentDictionary departmentDictionary) {
		this.departmentDictionary = departmentDictionary;
	}

	public QueryCriteria resolve(String question, QueryFilters explicitFilters) {
		if (question == null || question.isBlank()) {
			throw new IllegalArgumentException("question must not be blank.");
		}
		QueryFilters filters = explicitFilters == null ? QueryFilters.empty() : explicitFilters;

		String extractedDepartment = extractSingle(
				"department",
				"질문에 여러 학과가 포함되어 검색 대상을 결정할 수 없습니다.",
				departmentDictionary.findMentionedIn(question),
				Function.identity());
		QueryYears years = QueryYears.from(question);
		List<DocumentType> extractedDocumentTypes = extractDocumentTypes(question);

		String explicitDepartment = departmentDictionary.canonicalize(filters.department());
		String department = merge(
				"department",
				explicitDepartment,
				extractedDepartment,
				value -> departmentDictionary.canonicalize(value).replace(" ", ""));
		Integer admissionYear = merge("admissionYear", filters.admissionYear(), years.admissionYear(), Function.identity());
		Integer academicYear = merge("academicYear", filters.academicYear(), years.academicYear(), Function.identity());
		List<DocumentType> documentTypes = mergeDocumentTypes(filters.documentTypes(), extractedDocumentTypes);

		return new QueryCriteria(
				department,
				admissionYear,
				academicYear,
				documentTypes,
				filters.referenceDate());
	}

	private List<DocumentType> extractDocumentTypes(String question) {
		String compact = question.replaceAll("\\s+", "");
		// General requirements and other graduation policies also live in guides, not just credit tables.
		if (OTHER_GRADUATION_TOPICS.stream().anyMatch(compact::contains)) {
			return List.of();
		}
		boolean graduationCredits = compact.contains(MAJOR_CREDITS)
				|| (compact.contains(GRADUATION) && GRADUATION_COMPANION_WORDS.stream().anyMatch(compact::contains));
		return graduationCredits ? List.of(DocumentType.GRADUATION_REQUIREMENTS) : List.of();
	}

	private List<DocumentType> mergeDocumentTypes(List<DocumentType> explicit, List<DocumentType> extracted) {
		if (explicit == null || explicit.isEmpty()) {
			return extracted;
		}
		if (!extracted.isEmpty() && explicit.stream().noneMatch(extracted::contains)) {
			throw new QueryFilterConflictException("documentTypes");
		}
		return List.copyOf(new LinkedHashSet<>(explicit));
	}

	private <T, N> T merge(String field, T explicit, T extracted, Function<T, N> normalizer) {
		if (explicit != null && extracted != null
				&& !normalizer.apply(explicit).equals(normalizer.apply(extracted))) {
			throw new QueryFilterConflictException(field);
		}
		return explicit != null ? explicit : extracted;
	}

	private <T, N> T extractSingle(
			String field,
			String message,
			List<T> values,
			Function<T, N> normalizer) {
		MapBuilder<N, T> unique = new MapBuilder<>();
		for (T value : values) {
			unique.putIfAbsent(normalizer.apply(value), value);
		}
		if (unique.size() > 1) {
			throw new QueryFilterConflictException(field, message);
		}
		return unique.firstValue();
	}

	private static final class MapBuilder<K, V> {
		private final java.util.LinkedHashMap<K, V> values = new java.util.LinkedHashMap<>();

		void putIfAbsent(K key, V value) {
			values.putIfAbsent(key, value);
		}

		int size() {
			return values.size();
		}

		V firstValue() {
			return values.isEmpty() ? null : values.values().iterator().next();
		}
	}
}
