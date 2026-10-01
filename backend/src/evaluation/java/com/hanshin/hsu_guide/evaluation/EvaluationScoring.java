package com.hanshin.hsu_guide.evaluation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Pure scoring rules shared by the runner and its tests.
 */
public final class EvaluationScoring {

	/** A chunk whose non-whitespace text is less than this share of Hangul syllables is unreadable. */
	static final double MIN_HANGUL_RATIO = 0.1;

	private EvaluationScoring() {
	}

	public static boolean isRelevant(SourceLocation location, List<ExpectedSource> expected) {
		return expected.stream().anyMatch(source -> source.matches(location));
	}

	/** 1-based rank of the first relevant location, or null when none is relevant. */
	public static Integer firstRelevantRank(List<SourceLocation> retrieved, List<ExpectedSource> expected) {
		for (int index = 0; index < retrieved.size(); index++) {
			if (isRelevant(retrieved.get(index), expected)) {
				return index + 1;
			}
		}
		return null;
	}

	/** Share of evidence groups covered by at least one retrieved location, or null without expectations. */
	public static Double groupRecall(List<SourceLocation> retrieved, List<ExpectedSource> expected) {
		if (expected.isEmpty()) {
			return null;
		}
		Set<String> groups = new LinkedHashSet<>();
		Set<String> covered = new LinkedHashSet<>();
		for (int index = 0; index < expected.size(); index++) {
			ExpectedSource source = expected.get(index);
			String group = groupKey(source, index);
			groups.add(group);
			if (retrieved.stream().anyMatch(source::matches)) {
				covered.add(group);
			}
		}
		return (double) covered.size() / groups.size();
	}

	public static boolean isUnreadable(String content) {
		if (content == null) {
			return true;
		}
		int visible = 0;
		int hangul = 0;
		for (int index = 0; index < content.length(); index++) {
			char character = content.charAt(index);
			if (Character.isWhitespace(character)) {
				continue;
			}
			visible++;
			if (character >= '가' && character <= '힣') {
				hangul++;
			}
		}
		return visible == 0 || (double) hangul / visible < MIN_HANGUL_RATIO;
	}

	/** Keywords missing from the answer, ignoring whitespace so "10 권" still matches "10권". */
	public static List<String> missingKeywords(String answer, List<String> keywords) {
		String normalizedAnswer = stripWhitespace(answer);
		List<String> missing = new ArrayList<>();
		for (String keyword : keywords) {
			if (!normalizedAnswer.contains(stripWhitespace(keyword))) {
				missing.add(keyword);
			}
		}
		return missing;
	}

	public static List<String> forbiddenPhrasesFound(String answer, List<String> phrases) {
		String normalizedAnswer = stripWhitespace(answer);
		return phrases.stream()
				.filter(phrase -> normalizedAnswer.contains(stripWhitespace(phrase)))
				.toList();
	}

	/** The regular expressions (multiline) that occur in the answer. */
	public static List<String> patternsFound(String answer, List<String> patterns) {
		if (answer == null) {
			return List.of();
		}
		return patterns.stream()
				.filter(regex -> java.util.regex.Pattern.compile(regex, java.util.regex.Pattern.MULTILINE).matcher(answer).find())
				.toList();
	}

	/** Nearest-rank percentile; null for an empty sample. */
	public static Long percentile(List<Long> values, double percentile) {
		if (values.isEmpty()) {
			return null;
		}
		List<Long> sorted = values.stream().sorted().toList();
		int rank = (int) Math.ceil(percentile / 100.0 * sorted.size());
		return sorted.get(Math.max(0, Math.min(sorted.size() - 1, rank - 1)));
	}

	private static String groupKey(ExpectedSource source, int index) {
		return source.group() != null ? "group:" + source.group() : "source:" + index;
	}

	private static String stripWhitespace(String value) {
		return value == null ? "" : value.replaceAll("\\s+", "");
	}
}
