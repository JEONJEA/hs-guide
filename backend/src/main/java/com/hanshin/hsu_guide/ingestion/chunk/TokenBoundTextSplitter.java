package com.hanshin.hsu_guide.ingestion.chunk;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class TokenBoundTextSplitter {

	private static final String UNIT_SEPARATOR = "\n\n";

	private final ChunkTokenCounter tokenCounter;

	TokenBoundTextSplitter(ChunkTokenCounter tokenCounter) {
		this.tokenCounter = tokenCounter;
	}

	List<TextUnit> split(TextUnit unit, int maxTokens) {
		if (maxTokens < 1) {
			throw new IllegalArgumentException("maxTokens must be positive.");
		}
		if (tokenCounter.count(unit.text()) <= maxTokens) {
			return List.of(unit);
		}

		String[] sentences = unit.text().split("(?<=[.!?。！？])\\s+");
		if (sentences.length == 1) {
			return splitByCodePoint(unit, maxTokens);
		}

		List<TextUnit> result = new ArrayList<>();
		String current = "";
		for (String sentence : sentences) {
			String candidate = current.isEmpty() ? sentence : current + " " + sentence;
			if (tokenCounter.count(candidate) <= maxTokens) {
				current = candidate;
				continue;
			}
			if (!current.isEmpty()) {
				result.add(copy(unit, current, result.isEmpty() && unit.headingBoundary()));
				current = "";
			}
			if (tokenCounter.count(sentence) <= maxTokens) {
				current = sentence;
			}
			else {
				for (TextUnit part : splitByCodePoint(copy(unit, sentence, false), maxTokens)) {
					result.add(copy(part, part.text(), result.isEmpty() && unit.headingBoundary()));
				}
			}
		}
		if (!current.isEmpty()) {
			result.add(copy(unit, current, result.isEmpty() && unit.headingBoundary()));
		}
		return List.copyOf(result);
	}

	List<TextUnit> suffix(List<TextUnit> units, int maxTokens) {
		if (maxTokens <= 0 || units.isEmpty()) {
			return List.of();
		}
		List<TextUnit> reversed = new ArrayList<>();
		String selectedText = "";
		for (int index = units.size() - 1; index >= 0; index--) {
			TextUnit unit = units.get(index);
			String candidate = selectedText.isEmpty()
					? unit.text()
					: unit.text() + UNIT_SEPARATOR + selectedText;
			if (tokenCounter.count(candidate) <= maxTokens) {
				reversed.add(unit);
				selectedText = candidate;
				continue;
			}

			if (!reversed.isEmpty()) {
				break;
			}
			String structuralSuffix = longestSentenceSuffix(unit.text(), maxTokens);
			if (!structuralSuffix.isBlank()) {
				reversed.add(copy(unit, structuralSuffix, false));
				break;
			}
			String partial = longestCodePointSuffix(unit.text(), selectedText, maxTokens);
			if (!partial.isBlank()) {
				reversed.add(copy(unit, partial, false));
			}
			break;
		}
		Collections.reverse(reversed);
		return List.copyOf(reversed);
	}

	private String longestSentenceSuffix(String text, int maxTokens) {
		String[] sentences = text.split("(?<=[.!?。！？])\\s+");
		if (sentences.length < 2) {
			return "";
		}
		String best = "";
		for (int index = sentences.length - 1; index >= 0; index--) {
			String candidate = best.isEmpty() ? sentences[index] : sentences[index] + " " + best;
			if (tokenCounter.count(candidate) > maxTokens) {
				break;
			}
			best = candidate;
		}
		return best;
	}

	private List<TextUnit> splitByCodePoint(TextUnit unit, int maxTokens) {
		List<TextUnit> result = new ArrayList<>();
		String remaining = unit.text();
		while (!remaining.isEmpty()) {
			int end = longestPrefixEnd(remaining, maxTokens);
			if (end <= 0) {
				throw new IllegalArgumentException("maxTokens cannot fit one Unicode code point.");
			}
			String part = remaining.substring(0, end);
			result.add(copy(unit, part, result.isEmpty() && unit.headingBoundary()));
			remaining = remaining.substring(end);
		}
		return List.copyOf(result);
	}

	private int longestPrefixEnd(String text, int maxTokens) {
		int codePointCount = text.codePointCount(0, text.length());
		int low = 1;
		int high = codePointCount;
		int bestEnd = 0;
		while (low <= high) {
			int middle = (low + high) >>> 1;
			int end = text.offsetByCodePoints(0, middle);
			if (tokenCounter.count(text.substring(0, end)) <= maxTokens) {
				bestEnd = end;
				low = middle + 1;
			}
			else {
				high = middle - 1;
			}
		}
		return bestEnd;
	}

	private String longestCodePointSuffix(String text, String followingText, int maxTokens) {
		int codePointCount = text.codePointCount(0, text.length());
		int low = 0;
		int high = codePointCount;
		String best = "";
		while (low <= high) {
			int length = (low + high) >>> 1;
			int start = text.offsetByCodePoints(text.length(), -length);
			String suffix = text.substring(start);
			String candidate = followingText.isEmpty() ? suffix : suffix + UNIT_SEPARATOR + followingText;
			if (tokenCounter.count(candidate) <= maxTokens) {
				best = suffix;
				low = length + 1;
			}
			else {
				high = length - 1;
			}
		}
		return best;
	}

	private TextUnit copy(TextUnit source, String text, boolean headingBoundary) {
		return new TextUnit(
				text,
				source.heading(),
				source.pageStart(),
				source.pageEnd(),
				headingBoundary);
	}
}
