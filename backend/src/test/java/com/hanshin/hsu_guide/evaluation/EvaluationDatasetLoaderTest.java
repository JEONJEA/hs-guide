package com.hanshin.hsu_guide.evaluation;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EvaluationDatasetLoaderTest {

	private final EvaluationDatasetLoader loader = new EvaluationDatasetLoader();

	@Test
	void loadsSeparateHoldoutWithMultiTurnAndFactChecks() throws IOException {
		try (var stream = getClass().getResourceAsStream("/hsu-rag-holdout.yaml")) {
			var dataset = loader.load(stream.readAllBytes());
			assertThat(dataset.cases()).hasSize(10);
			assertThat(dataset.cases()).anySatisfy(c -> assertThat(c.turns()).hasSize(2));
			assertThat(dataset.cases()).anySatisfy(c -> assertThat(c.expectedFacts()).isNotEmpty());
			loader.requireKnownDocuments(dataset, manifestTitles());
		}
	}

	@Test
	void phoneDirectoryDatasetChecksTheFormatOfEveryAnsweredCase() throws IOException {
		try (var stream = getClass().getResourceAsStream("/hsu-rag-phone-directory.yaml")) {
			var dataset = loader.load(stream.readAllBytes());
			loader.requireKnownDocuments(dataset, manifestTitles());
			// The first ten questions are the original set; follow-up questions are tagged.
			assertThat(dataset.cases().subList(0, 10)).noneMatch(c -> c.tags().contains("followup-2"));
			assertThat(dataset.cases().subList(10, dataset.cases().size())).allMatch(c -> c.tags().contains("followup-2"));
			assertThat(dataset.cases().stream()
					.filter(c -> c.expectedStatus() == OutcomeStatus.ANSWERED && !c.tags().contains("guard")))
					.allSatisfy(c -> assertThat(c.forbiddenAnswerPatterns()).as(c.id()).hasSize(2));
		}
	}

	@Test
	void bundledDatasetIsValidAndCoversEverySpecCategory() throws IOException {
		EvaluationDataset dataset = loader.load(bundledDataset());

		assertThat(dataset.cases()).hasSizeBetween(20, 60);
		assertThat(dataset.cases()).anySatisfy(evaluationCase ->
				assertThat(evaluationCase.followUpAnswer()).isNotBlank());
		assertThat(dataset.sha256()).hasSize(64);
		Set<CaseCategory> categories = dataset.cases().stream()
				.map(EvaluationCase::category)
				.collect(Collectors.toCollection(() -> EnumSet.noneOf(CaseCategory.class)));
		assertThat(categories).containsAll(EnumSet.allOf(CaseCategory.class));
		assertThat(dataset.cases()).allSatisfy(evaluationCase -> {
			if (evaluationCase.expectedStatus() == OutcomeStatus.ANSWERED) {
				assertThat(evaluationCase.expectedSources()).as(evaluationCase.id()).isNotEmpty();
			}
		});
	}

	@Test
	void bundledDatasetOnlyReferencesDocumentsInTheIngestionManifest() throws IOException {
		EvaluationDataset dataset = loader.load(bundledDataset());

		loader.requireKnownDocuments(dataset, manifestTitles());
	}

	@Test
	void parsesFiltersCriteriaGroupsAndDefaults() {
		EvaluationDataset dataset = loader.load(yaml("""
				version: 3
				cases:
				  - id: grad
				    category: FILTER
				    question: "2021학번 컴퓨터공학부 졸업요건"
				    filters: { admissionYear: 2021 }
				    expectedCriteria: { department: "컴퓨터공학부", admissionYear: 2021, documentTypes: [GRADUATION_REQUIREMENTS] }
				    expectedStatus: ANSWERED
				    alsoAcceptable: [INSUFFICIENT_EVIDENCE]
				    expectedSources:
				      - { document: "A", pages: [3], group: g }
				    tags: [known-gap-x]
				  - id: empty-criteria
				    category: NO_ANSWER
				    question: "셔틀버스"
				    expectedCriteria: {}
				    expectedStatus: INSUFFICIENT_EVIDENCE
				"""));

		EvaluationCase grad = dataset.cases().getFirst();
		assertThat(dataset.version()).isEqualTo(3);
		assertThat(grad.filters().admissionYear()).isEqualTo(2021);
		assertThat(grad.expectedCriteria().documentTypes()).containsExactly(DocumentType.GRADUATION_REQUIREMENTS);
		assertThat(grad.acceptableStatuses())
				.containsExactly(OutcomeStatus.ANSWERED, OutcomeStatus.INSUFFICIENT_EVIDENCE);
		assertThat(grad.expectedSources().getFirst().group()).isEqualTo("g");
		assertThat(grad.knownGap()).isTrue();

		EvaluationCase empty = dataset.cases().get(1);
		assertThat(empty.expectedCriteria()).isNotNull();
		assertThat(empty.expectedCriteria().department()).isNull();
		assertThat(empty.expectedCriteria().documentTypes()).isEmpty();
		assertThat(empty.filters()).isEqualTo(EvaluationFilters.empty());
		assertThat(empty.knownGap()).isFalse();
	}

	@Test
	void rejectsDuplicateIdsUnknownFieldsAndInvalidPages() {
		assertThatThrownBy(() -> loader.load(yaml("""
				version: 1
				cases:
				  - { id: a, category: NO_ANSWER, question: q, expectedStatus: INSUFFICIENT_EVIDENCE }
				  - { id: a, category: NO_ANSWER, question: q, expectedStatus: INSUFFICIENT_EVIDENCE }
				""")))
				.hasMessageContaining("Duplicate evaluation case id: a");

		assertThatThrownBy(() -> loader.load(yaml("""
				version: 1
				cases:
				  - { id: a, category: NO_ANSWER, question: q, expectedStatus: INSUFFICIENT_EVIDENCE, shouldRefuse: true }
				""")))
				.hasMessageContaining("Evaluation case #1 is invalid");

		assertThatThrownBy(() -> loader.load(yaml("""
				version: 1
				cases:
				  - id: a
				    category: SIMPLE_FACT
				    question: q
				    expectedStatus: ANSWERED
				    expectedSources: [{ document: "A", pages: [0] }]
				""")))
				.hasMessageContaining("pages must be positive");
	}

	@Test
	void rejectsCriteriaOnFilterConflictCasesAndUnknownDocuments() {
		assertThatThrownBy(() -> loader.load(yaml("""
				version: 1
				cases:
				  - { id: a, category: FILTER, question: q, expectedStatus: FILTER_CONFLICT, expectedCriteria: {} }
				""")))
				.hasMessageContaining("cannot declare expectedCriteria");

		EvaluationDataset dataset = loader.load(yaml("""
				version: 1
				cases:
				  - id: a
				    category: SIMPLE_FACT
				    question: q
				    expectedStatus: ANSWERED
				    expectedSources: [{ document: "없는 문서", pages: [1] }]
				"""));
		assertThatThrownBy(() -> loader.requireKnownDocuments(dataset, Set.of("휴학 안내")))
				.hasMessageContaining("a -> 없는 문서");
	}

	private static byte[] bundledDataset() throws IOException {
		try (InputStream input = EvaluationDatasetLoaderTest.class.getClassLoader()
				.getResourceAsStream("hsu-rag-eval.yaml")) {
			assertThat(input).as("bundled dataset on the classpath").isNotNull();
			return input.readAllBytes();
		}
	}

	@SuppressWarnings("unchecked")
	private static Set<String> manifestTitles() throws IOException {
		String manifest = Files.readString(Path.of("..", "docs", "document-metadata.yaml"), StandardCharsets.UTF_8);
		List<Map<String, Object>> entries = new Yaml(new SafeConstructor(new LoaderOptions())).load(manifest);
		return entries.stream().map(entry -> (String) entry.get("title")).collect(Collectors.toSet());
	}

	private static byte[] yaml(String value) {
		return value.getBytes(StandardCharsets.UTF_8);
	}
}
