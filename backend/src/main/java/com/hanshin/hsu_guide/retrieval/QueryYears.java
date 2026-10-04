package com.hanshin.hsu_guide.retrieval;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Year meaning is independent of topic-specific retrieval ranking hints. */
record QueryYears(Integer admissionYear, Integer academicYear) {
	private static final String YEAR = "(?<!\\d)((?:19|20|21)\\d{2}|\\d{2})(?!\\d)";
	private static final Pattern ADMISSION = Pattern.compile(YEAR
			+ "\\s*(?:학번|(?:학년도|년도|년)?\\s*(?:에\\s*)?(?:신|편)?입학(?!식)(?:년도|연도|년)?)");
	private static final Pattern QUERY_YEAR = Pattern.compile(YEAR + "\\s*(학년도|년도|년)");
	private static final Pattern DATE_QUERY = Pattern.compile(
			"일정|기간|날짜|언제|며칠|몇월|마감|개강|종강|졸업식|입학식|등록일|납부일|신청일");
	private static final Pattern DURATION = Pattern.compile("^(?:간|동안|째|차|정도|이상|이하|미만|넘게)");
	private static final Pattern POLICY_HISTORY = Pattern.compile(
			"^(?:부터는|부터|이후|에는|에)?(?:시작|시행|개정|신설|도입|변경|폐지|의무화|적용된|적용됐)");

	static QueryYears from(String question) {
		Set<Integer> admissions = new LinkedHashSet<>();
		List<Span> admissionSpans = new ArrayList<>();
		var admission = ADMISSION.matcher(question);
		while (admission.find()) {
			admissions.add(fourDigitYear(admission.group(1)));
			admissionSpans.add(new Span(admission.start(), admission.end()));
		}
		Set<Integer> academicYears = new LinkedHashSet<>();
		boolean asksDate = DATE_QUERY.matcher(question.replaceAll("\\s+", "")).find();
		var year = QUERY_YEAR.matcher(question);
		while (year.find()) {
			int start = year.start();
			if (admissionSpans.stream().anyMatch(span -> span.start() <= start && start < span.end())) continue;
			boolean academic = year.group(2).equals("학년도");
			String following = question.substring(year.end()).replaceAll("\\s+", "");
			if (!academic && (!asksDate || DURATION.matcher(following).find()
					|| POLICY_HISTORY.matcher(following).find())) continue;
			academicYears.add(fourDigitYear(year.group(1)));
		}
		return new QueryYears(single(admissions, "admissionYear"), single(academicYears, "academicYear"));
	}

	private static int fourDigitYear(String digits) {
		int year = Integer.parseInt(digits);
		return digits.length() == 4 ? year : year <= 79 ? 2000 + year : 1900 + year;
	}

	private static Integer single(Set<Integer> years, String field) {
		if (years.size() > 1) {
			throw new QueryFilterConflictException(field, "질문에 서로 다른 " + field + " 조건이 포함되어 있습니다.");
		}
		return years.stream().findFirst().orElse(null);
	}

	private record Span(int start, int end) {}
}
