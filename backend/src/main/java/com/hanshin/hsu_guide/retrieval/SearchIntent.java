package com.hanshin.hsu_guide.retrieval;

import java.util.ArrayList;
import java.util.List;

/** Soft ranking hints only: applicability and explicit document filters remain authoritative. */
record SearchIntent(String topicPattern, String facetPattern, boolean generalGraduation, boolean asksLocation) {
	static SearchIntent from(String question) {
		String text = question == null ? "" : question.replaceAll("\\s+", "");
		List<String> topics = List.of("복수전공", "부전공", "다전공", "융합전공", "특화전공", "마이크로전공",
				"휴학", "복학", "전과", "계절학기", "실기고사").stream().filter(text::contains).toList();
		List<String> facets = new ArrayList<>();
		if (text.matches(".*(언제|기간|시기|몇학년|자격|조건).*")) facets.add("신청[[:space:]]*(기간|자격)|신청학과");
		if (text.matches(".*(필수|의무|꼭|반드시).*")) facets.add("의무|필수");
		if (text.matches(".*(학점|이수).*")) facets.add("이수학점");
		if (text.matches(".*(포기|취소).*")) facets.add("포기|취소");
		boolean graduation = (text.contains("졸업요건") || text.contains("졸업조건"))
				&& topics.isEmpty() && !text.matches(".*(논문|인증|시험|봉사|증명|신청|장학).*");
		return new SearchIntent(pattern(topics), pattern(facets), graduation,
				text.matches(".*(어디|장소|위치|주소).*"));
	}

	private static String pattern(List<String> values) {
		return values.isEmpty() ? "a^" : String.join("|", values);
	}
}
