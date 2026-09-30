package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.document.domain.DocumentType;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class QueryFilterResolver {

	private static final Pattern ADMISSION_YEAR = Pattern.compile(
			"(?<!\\d)((?:19|20|21)\\d{2})\\s*(?:학번|(?:년(?:도)?\\s*)?입학(?:년도|연도|년)?)");
	private static final Pattern ACADEMIC_YEAR = Pattern.compile(
			"(?<!\\d)((?:19|20|21)\\d{2})\\s*학년도");
	// Question keywords become a hard document-type filter only for graduation requirements, whose
	// admission-year tables must not be mixed with other documents. Other topics ("장학금", "복수전공",
	// "규정", ...) are answered by several document types, so filtering on them hid valid answers in the
	// evaluation baseline (docs/evaluation/README.md). Explicit filters.documentTypes still filter.
	private static final List<DocumentTypeKeyword> DOCUMENT_TYPE_KEYWORDS = List.of(
			new DocumentTypeKeyword(DocumentType.GRADUATION_REQUIREMENTS, List.of("졸업요건", "졸업학점", "졸업 요건")));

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
		Integer extractedAdmissionYear = extractYear(question, ADMISSION_YEAR, "admissionYear");
		Integer extractedAcademicYear = extractYear(question, ACADEMIC_YEAR, "academicYear");
		List<DocumentType> extractedDocumentTypes = extractDocumentTypes(question);

		String explicitDepartment = departmentDictionary.canonicalize(filters.department());
		String department = merge(
				"department",
				explicitDepartment,
				extractedDepartment,
				value -> departmentDictionary.canonicalize(value).replace(" ", ""));
		Integer admissionYear = merge("admissionYear", filters.admissionYear(), extractedAdmissionYear, Function.identity());
		Integer academicYear = merge("academicYear", filters.academicYear(), extractedAcademicYear, Function.identity());
		List<DocumentType> documentTypes = mergeDocumentTypes(filters.documentTypes(), extractedDocumentTypes);

		return new QueryCriteria(
				department,
				admissionYear,
				academicYear,
				documentTypes,
				filters.referenceDate());
	}

	private Integer extractYear(String question, Pattern pattern, String field) {
		Matcher matcher = pattern.matcher(question);
		Set<Integer> years = new LinkedHashSet<>();
		while (matcher.find()) {
			years.add(Integer.parseInt(matcher.group(1)));
		}
		return extractSingle(
				field,
				"질문에 서로 다른 " + field + " 조건이 포함되어 있습니다.",
				new ArrayList<>(years),
				Function.identity());
	}

	private List<DocumentType> extractDocumentTypes(String question) {
		Set<DocumentType> result = new LinkedHashSet<>();
		for (DocumentTypeKeyword candidate : DOCUMENT_TYPE_KEYWORDS) {
			if (candidate.keywords().stream().anyMatch(question::contains)) {
				result.add(candidate.type());
			}
		}
		return List.copyOf(result);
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

	private record DocumentTypeKeyword(DocumentType type, List<String> keywords) {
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
