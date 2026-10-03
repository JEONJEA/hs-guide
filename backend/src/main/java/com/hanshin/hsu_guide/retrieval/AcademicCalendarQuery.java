package com.hanshin.hsu_guide.retrieval;

import java.util.regex.Pattern;

/** Calendar ranking hints; explicit applicability and document filters still take precedence. */
record AcademicCalendarQuery(String topicPattern, String semesterPattern) {
	private static final Pattern SEMESTER = Pattern.compile("([12])학기");

	static AcademicCalendarQuery from(String question) {
		String text = question == null ? "" : question.replaceAll("\\s+", "");
		String topic = "a^";
		if (text.matches(".*(언제|기간|일정|날짜|며칠|몇월|부터|까지).*")) {
			if (text.matches(".*(성적조회|성적확인|성적열람|성적발표|성적나오|성적정정).*")) {
				topic = "성적[[:space:]]*조회|이의신청|정정기간";
			}
			else if (text.contains("성적") && text.contains("이의신청")) {
				topic = "성적[[:space:]]*조회|이의신청|정정기간";
			}
			else if (text.contains("성적입력")) topic = "성적[[:space:]]*입력";
			else if (text.matches(".*(기말고사|기말시험).*")) topic = "기말[[:space:]]*(고사|시험)";
			else if (text.matches(".*(중간고사|중간시험).*")) topic = "중간[[:space:]]*(고사|시험)";
		}
		var semester = SEMESTER.matcher(text);
		return new AcademicCalendarQuery(topic, semester.find() ? semester.group(1) + "[[:space:]]*학기" : "a^");
	}

	boolean active() { return !topicPattern.equals("a^"); }
}
