package com.hanshin.hsu_guide.ingestion.chunk;

import java.util.regex.Pattern;

final class HeadingDetector {

	private static final Pattern ARTICLE_HEADING = Pattern.compile(
			"^제\\s*\\d+\\s*(?:장|절|관|조)(?:\\s*의\\s*\\d+)?(?:\\s*\\([^)]*\\))?(?:\\s+.*)?$");
	private static final Pattern NUMBERED_HEADING = Pattern.compile(
			"^(?:\\d+[.)]|\\d+(?:\\.\\d+)+|[가-힣][.)]|\\(\\d+\\))\\s+\\S.*$");
	private static final Pattern TERMINAL_PUNCTUATION = Pattern.compile(".*[.!?。！？:]$");

	boolean isHeading(String line) {
		if (line == null || line.isBlank()) {
			return false;
		}
		String candidate = line.strip();
		if (ARTICLE_HEADING.matcher(candidate).matches()) {
			return true;
		}
		boolean shortLine = candidate.codePointCount(0, candidate.length()) <= 40;
		boolean hasTerminalPunctuation = TERMINAL_PUNCTUATION.matcher(candidate).matches();
		if (NUMBERED_HEADING.matcher(candidate).matches()) {
			return shortLine && !hasTerminalPunctuation;
		}
		return false;
	}
}
