package com.hanshin.hsu_guide.chat.application;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

public final class CitationValidator {

	private static final int MAX_ANSWER_LENGTH = 4_000;
	private static final Pattern INTERNAL_SOURCE_CITATION = Pattern.compile(
			"\\h*(?:\\(\\s*S\\d+(?:\\s*,\\s*S\\d+)*\\s*\\)|\\[\\s*S\\d+(?:\\s*,\\s*S\\d+)*\\s*])",
			Pattern.CASE_INSENSITIVE);

	public CitationValidation validateAnswered(AnswerDraft draft, GroundedContext context) {
		if (draft == null
				|| draft.decision() != AnswerDecision.ANSWERED
				|| draft.answer() == null
				|| draft.answer().isBlank()
				|| draft.answer().length() > MAX_ANSWER_LENGTH
				|| draft.citedSourceIds().isEmpty()) {
			return CitationValidation.invalid();
		}

		Set<String> uniqueIds = new LinkedHashSet<>();
		for (String rawId : draft.citedSourceIds()) {
			if (rawId == null || rawId.isBlank()) {
				return CitationValidation.invalid();
			}
			String sourceId = rawId.trim();
			if (context.find(sourceId) == null) {
				return CitationValidation.invalid();
			}
			uniqueIds.add(sourceId);
		}

		List<GroundedSource> citedSources = uniqueIds.stream()
				.map(context::find)
				.toList();
		String answer = INTERNAL_SOURCE_CITATION.matcher(draft.answer()).replaceAll("").trim();
		if (answer.isBlank()) {
			return CitationValidation.invalid();
		}
		return new CitationValidation(true, answer, citedSources);
	}
}
