package com.hanshin.hsu_guide.ingestion.chunk;

import java.util.regex.Pattern;

final class HeadingDetector {

	private static final Pattern ARTICLE_HEADING = Pattern.compile(
			"^제\\s*\\d+\\s*(?:장|절|관|조)(?:\\s*의\\s*\\d+)?(?:\\s*\\([^)]*\\))?(?:\\s+.*)?$");
	// Korean list markers are the ganada sequence only; a sentence ending such as "함." is not a marker.
	// List numbers have at most two digits and are not followed by another number, so date lines such
	// as "2025. 12. 29(월)" or "12. 31(수) 18:00까지" are not headings.
	private static final Pattern NUMBERED_HEADING = Pattern.compile(
			"^(?:\\d{1,2}[.)]|\\d{1,2}(?:\\.\\d+)+|[가나다라마바사아자차카타파하][.)]|\\(\\d{1,2}\\))\\s*(?!\\d)\\S.*$");
	// Appendix table titles such as "(별표 1-23) 계열·전공별 최소 전공 이수학점 현황(2023학번부터 적용)".
	private static final Pattern APPENDIX_TABLE_HEADING = Pattern.compile(
			"^\\(\\s*별표\\s*\\d+(?:\\s*-\\s*\\d+)*\\s*\\)\\s*\\S.*$");
	private static final int MAX_APPENDIX_TABLE_HEADING_LENGTH = 80;
	private static final Pattern TERMINAL_PUNCTUATION = Pattern.compile(".*[.!。！:]$");

	boolean isSectionHeading(String line) {
		return line.matches("^\\d{1,2}\\.\\s*(?![\\s\\d])\\S.*$") && !line.endsWith(">");
	}

	boolean isSubheading(String line) {
		return line.matches("^(?:\\d{1,2}\\)|[가나다라마바사아자차카타파하][.)]|\\(\\d{1,2}\\)).*$");
	}

	boolean isHeading(String line) {
		if (line == null || line.isBlank()) {
			return false;
		}
		String candidate = line.strip();
		if (ARTICLE_HEADING.matcher(candidate).matches()) {
			return true;
		}
		if (APPENDIX_TABLE_HEADING.matcher(candidate).matches()) {
			return candidate.codePointCount(0, candidate.length()) <= MAX_APPENDIX_TABLE_HEADING_LENGTH;
		}
		boolean shortLine = candidate.codePointCount(0, candidate.length()) <= 40;
		boolean hasTerminalPunctuation = TERMINAL_PUNCTUATION.matcher(candidate).matches();
		if (NUMBERED_HEADING.matcher(candidate).matches()) {
			return shortLine && !hasTerminalPunctuation;
		}
		return false;
	}
}
