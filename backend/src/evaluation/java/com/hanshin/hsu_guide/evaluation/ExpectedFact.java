package com.hanshin.hsu_guide.evaluation;

import java.util.List;
import java.util.regex.Pattern;

/** A conservative sentence-level check; passing is not proof of semantic entailment. */
public record ExpectedFact(String label, String subjectPattern, String attributePattern,
		String scopePattern, String value, String unit, List<String> forbiddenPatterns) {
	public ExpectedFact {
		forbiddenPatterns = forbiddenPatterns == null ? List.of() : List.copyOf(forbiddenPatterns);
		if (label == null || label.isBlank() || value == null || value.isBlank() || unit == null || unit.isBlank()) {
			throw new IllegalArgumentException("Fact checks need label, value and unit.");
		}
		for (String regex : List.of(subjectPattern == null ? "" : subjectPattern,
				attributePattern == null ? "" : attributePattern, scopePattern == null ? "" : scopePattern)) Pattern.compile(regex);
		forbiddenPatterns.forEach(Pattern::compile);
	}

	public boolean matches(String answer) {
		if (answer == null || forbiddenPatterns.stream().anyMatch(regex -> Pattern.compile(regex).matcher(answer).find())) return false;
		String numeric = "(?<![\\d.])" + Pattern.quote(value) + "\\s*" + Pattern.quote(unit);
		Pattern fact = Pattern.compile(numeric);
		Pattern denied = Pattern.compile(numeric + "\\s*(?:은|는|이|가)?\\s*(?:아니|아닙|아님)");
		for (String sentence : answer.split("[。!?\\n]|(?<!\\d)\\.(?!\\d)")) {
			if (fact.matcher(sentence).find() && !denied.matcher(sentence).find()
					&& contains(sentence, subjectPattern) && contains(sentence, attributePattern) && contains(sentence, scopePattern)) return true;
		}
		return false;
	}
	private boolean contains(String sentence, String regex) {
		return regex == null || regex.isBlank() || Pattern.compile(regex).matcher(sentence).find();
	}
}
