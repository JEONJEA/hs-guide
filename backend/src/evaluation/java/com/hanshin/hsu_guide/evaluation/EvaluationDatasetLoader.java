package com.hanshin.hsu_guide.evaluation;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class EvaluationDatasetLoader {

	private final ObjectMapper objectMapper = JsonMapper.builder()
			.enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
			.build();

	public EvaluationDataset load(byte[] yamlBytes) {
		Object root = new Yaml(new SafeConstructor(new LoaderOptions()))
				.load(new String(yamlBytes, StandardCharsets.UTF_8));
		if (!(root instanceof Map<?, ?> document)) {
			throw new IllegalArgumentException("Evaluation dataset must be a YAML mapping.");
		}
		if (!(document.get("version") instanceof Integer version)) {
			throw new IllegalArgumentException("Evaluation dataset requires an integer version.");
		}
		if (!(document.get("cases") instanceof List<?> rawCases) || rawCases.isEmpty()) {
			throw new IllegalArgumentException("Evaluation dataset requires at least one case.");
		}

		List<EvaluationCase> cases = new ArrayList<>(rawCases.size());
		for (int index = 0; index < rawCases.size(); index++) {
			try {
				cases.add(objectMapper.convertValue(rawCases.get(index), EvaluationCase.class));
			}
			catch (JacksonException | IllegalArgumentException exception) {
				throw new IllegalArgumentException(
						"Evaluation case #" + (index + 1) + " is invalid: " + exception.getMessage(), exception);
			}
		}
		validate(cases);
		return new EvaluationDataset(version, cases, sha256(yamlBytes));
	}

	/**
	 * Fails when a case names a document that is not in {@code knownDocuments}, so a renamed or
	 * missing document is caught before any metric is computed.
	 */
	public void requireKnownDocuments(EvaluationDataset dataset, Set<String> knownDocuments) {
		List<String> unknown = new ArrayList<>();
		for (EvaluationCase evaluationCase : dataset.cases()) {
			for (ExpectedSource source : evaluationCase.expectedSources()) {
				if (!knownDocuments.contains(source.document())) {
					unknown.add(evaluationCase.id() + " -> " + source.document());
				}
			}
		}
		if (!unknown.isEmpty()) {
			throw new IllegalArgumentException("Evaluation cases reference unknown documents: " + unknown);
		}
	}

	private void validate(List<EvaluationCase> cases) {
		Set<String> ids = new HashSet<>();
		for (EvaluationCase evaluationCase : cases) {
			String id = evaluationCase.id();
			if (id == null || id.isBlank()) {
				throw new IllegalArgumentException("Every evaluation case needs an id.");
			}
			if (!ids.add(id)) {
				throw new IllegalArgumentException("Duplicate evaluation case id: " + id);
			}
			if (evaluationCase.category() == null) {
				throw new IllegalArgumentException(id + ": category is required.");
			}
			if (evaluationCase.question() == null || evaluationCase.question().isBlank()) {
				throw new IllegalArgumentException(id + ": question is required.");
			}
			if (evaluationCase.expectedStatus() == null || evaluationCase.expectedStatus() == OutcomeStatus.ERROR) {
				throw new IllegalArgumentException(id + ": expectedStatus must be a non-error outcome.");
			}
			if (evaluationCase.expectedStatus() == OutcomeStatus.FILTER_CONFLICT
					&& evaluationCase.expectedCriteria() != null) {
				throw new IllegalArgumentException(id + ": a FILTER_CONFLICT case cannot declare expectedCriteria.");
			}
			for (ExpectedSource source : evaluationCase.expectedSources()) {
				if (source.document() == null || source.document().isBlank()) {
					throw new IllegalArgumentException(id + ": every expected source needs a document.");
				}
				if (source.pages().isEmpty() || source.pages().stream().anyMatch(page -> page == null || page < 1)) {
					throw new IllegalArgumentException(id + ": expected source pages must be positive.");
				}
			}
		}
	}

	private static String sha256(byte[] bytes) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is not available.", exception);
		}
	}
}
