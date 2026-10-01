package com.hanshin.hsu_guide.retrieval;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Restores the visually reviewed merged-cell range of the 2024 appendix (PDF p2).
 * Numbers come from the retrieved source text, never from a stored question or answer.
 * Unrecognized layouts pass through unchanged. See docs/evaluation/20261001-context-fix.md.
 */
final class ReviewedGraduationTableText {
	private static final String ROW = "((?:\\d+\\s+){6}\\d+)";
	private static final Pattern AI_SW = Pattern.compile(
			"AI·SW\\s*계열\\s*AI·\\s*SW\\s*AI·SW학\\s*소프트웨어\\s*" + ROW
			+ "\\s*인공지능\\s*데이터사이언스\\s*XR콘텐츠\\s*지능형IoT\\s*휴먼머신인터랙션"
			+ "\\s*AI시스템반도체학\\s*" + ROW);

	static String normalize(String content) {
		if (!content.contains("(2024학번부터 적용)")) return content;
		Matcher matcher = AI_SW.matcher(content);
		return matcher.replaceAll(match -> Matcher.quoteReplacement(
				"AI·SW계열에는 AI·SW학과 AI시스템반도체학의 두 기준이 있습니다.\n"
				+ "AI·SW학 (세부전공 공통 행: 소프트웨어·인공지능·데이터사이언스·XR콘텐츠·지능형IoT·휴먼머신인터랙션): "
				+ match.group(1).replaceAll("\\s+", " ")
				+ "\n" + labeledCredits("AI·SW학", match.group(1))
				+ "\nAI시스템반도체학 (별도 행): " + match.group(2).replaceAll("\\s+", " ")
				+ "\n" + labeledCredits("AI시스템반도체학", match.group(2))));
	}

	private static String labeledCredits(String major, String row) {
		String[] credits = row.strip().split("\\s+");
		return major + ": 단일전공 계열공통학점 " + credits[0] + "학점; 단일전공 전공학점 " + credits[1]
				+ "학점; 단일전공 합계 " + credits[2] + "학점; 다전공 제1전공 계열공통학점 " + credits[3]
				+ "학점; 다전공 제1전공 전공학점 " + credits[4] + "학점; 다전공 제2전공 전공학점 " + credits[5]
				+ "학점; 졸업학점 " + credits[6] + "학점";
	}
}
