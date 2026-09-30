package com.hanshin.hsu_guide.evaluation;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public record EvaluationReport(
		String runId,
		String startedAt,
		long durationMillis,
		EvaluationMode mode,
		GitInfo git,
		DatasetInfo dataset,
		RunConfiguration configuration,
		List<DocumentInventory> documents,
		EvaluationMetrics metrics,
		List<QualityGate> qualityGates,
		List<CaseResult> cases) {

	public EvaluationReport {
		documents = List.copyOf(documents);
		qualityGates = List.copyOf(qualityGates);
		cases = List.copyOf(cases);
	}

	public record GitInfo(String commit, Boolean dirty) {
	}

	public record DatasetInfo(String source, int version, String sha256, int caseCount) {
	}

	public record RunConfiguration(
			String chatModel,
			String embeddingModel,
			int embeddingDimensions,
			int topK,
			double minScore,
			int chunkMaxTokens,
			int chunkOverlapTokens,
			String chunkingAlgorithmVersion,
			String tokenUsage) {
	}

	public record DocumentInventory(
			long id,
			String title,
			String documentType,
			String status,
			Integer pageCount,
			int chunkCount,
			Integer academicYear,
			Integer admissionYearFrom,
			Integer admissionYearTo) {
	}

	/** {@code passed} is null when the gate cannot be measured in this mode. */
	public record QualityGate(String name, String target, String actual, Boolean passed) {
	}

	/** Quality gates from SPEC.md 9.5. */
	public static List<QualityGate> qualityGates(EvaluationMetrics metrics) {
		List<QualityGate> gates = new ArrayList<>();
		Double recall = metrics.retrieval().recallAtK();
		gates.add(new QualityGate(
				"Recall@K", ">= 0.85", format(recall), recall == null ? null : recall >= 0.85));

		EvaluationMetrics.GenerationMetrics generation = metrics.generation();
		if (generation == null) {
			gates.add(new QualityGate("존재하지 않는 문서·페이지 출처", "0건", "full 모드에서 측정", null));
			gates.add(new QualityGate("인용 유효성", "100%", "full 모드에서 측정", null));
			gates.add(new QualityGate("근거 없음 질문 거부 성공률", ">= 0.90", "full 모드에서 측정", null));
		}
		else {
			gates.add(new QualityGate(
					"존재하지 않는 문서·페이지 출처", "0건",
					generation.invalidSources() + "건", generation.invalidSources() == 0));
			Double validity = generation.citationValidity();
			gates.add(new QualityGate(
					"인용 유효성", "100%", format(validity), validity == null ? null : validity == 1.0));
			Double refusal = generation.refusalSuccessRate();
			gates.add(new QualityGate(
					"근거 없음 질문 거부 성공률", ">= 0.90", format(refusal), refusal == null ? null : refusal >= 0.90));
		}
		gates.add(new QualityGate("모델·chunking·Top-K·filter 설정 기록", "기록됨", "기록됨", true));
		return gates;
	}

	static String format(Double value) {
		return value == null ? "-" : String.format(Locale.ROOT, "%.3f", value);
	}
}
