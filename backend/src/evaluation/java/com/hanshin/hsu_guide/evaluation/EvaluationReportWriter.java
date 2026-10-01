package com.hanshin.hsu_guide.evaluation;

import com.hanshin.hsu_guide.evaluation.CaseResult.AnswerSourceResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.GenerationResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.RetrievalResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.RetrievedChunkResult;
import com.hanshin.hsu_guide.evaluation.EvaluationMetrics.GenerationMetrics;
import com.hanshin.hsu_guide.evaluation.EvaluationMetrics.RetrievalMetrics;
import com.hanshin.hsu_guide.evaluation.EvaluationMetrics.Summary;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import static com.hanshin.hsu_guide.evaluation.EvaluationReport.format;

public final class EvaluationReportWriter {

	private static final int ANSWER_PREVIEW_LENGTH = 300;

	private final ObjectMapper objectMapper = JsonMapper.builder()
			.enable(SerializationFeature.INDENT_OUTPUT)
			.build();

	public List<Path> write(EvaluationReport report, Path directory) throws IOException {
		Files.createDirectories(directory);
		String baseName = report.runId() + "-" + report.mode().name().toLowerCase(Locale.ROOT);
		Path json = directory.resolve(baseName + ".json");
		Path markdown = directory.resolve(baseName + ".md");
		Files.writeString(json, objectMapper.writeValueAsString(report) + "\n", StandardCharsets.UTF_8);
		Files.writeString(markdown, toMarkdown(report), StandardCharsets.UTF_8);
		return List.of(json, markdown);
	}

	String toMarkdown(EvaluationReport report) {
		StringBuilder out = new StringBuilder();
		EvaluationMetrics metrics = report.metrics();

		out.append("# RAG 평가 결과 ").append(report.runId()).append(" (").append(report.mode()).append(")\n\n");
		out.append("- 실행 시각: ").append(report.startedAt()).append('\n');
		out.append("- 소요 시간: ").append(report.durationMillis() / 1000.0).append("초\n");
		out.append("- 커밋: `").append(report.git().commit()).append('`')
				.append(Boolean.TRUE.equals(report.git().dirty()) ? " (커밋되지 않은 변경 있음)" : "").append('\n');
		out.append("- 데이터셋: `").append(report.dataset().source()).append("` v").append(report.dataset().version())
				.append(", 문항 ").append(report.dataset().caseCount()).append("개, sha256 `")
				.append(report.dataset().sha256(), 0, 12).append("`\n\n");

		EvaluationReport.RunConfiguration config = report.configuration();
		out.append("## 설정\n\n| 항목 | 값 |\n|---|---|\n");
		row(out, "Chat model", config.chatModel());
		row(out, "Embedding model", config.embeddingModel() + " (" + config.embeddingDimensions() + "차원)");
		row(out, "Top-K / 최소 점수", config.topK() + " / " + config.minScore());
		row(out, "Chunking", config.chunkingAlgorithmVersion() + ", max " + config.chunkMaxTokens()
				+ " tokens, overlap " + config.chunkOverlapTokens());
		row(out, "Token 사용량", config.tokenUsage());
		out.append('\n');

		out.append("## 품질 게이트 (SPEC 9.5)\n\n| 게이트 | 목표 | 결과 | 통과 |\n|---|---|---|---|\n");
		for (EvaluationReport.QualityGate gate : report.qualityGates()) {
			out.append("| ").append(gate.name()).append(" | ").append(gate.target()).append(" | ")
					.append(gate.actual()).append(" | ").append(mark(gate.passed())).append(" |\n");
		}
		out.append('\n');

		out.append("## 검색\n\n| 지표 | 전체 | known-gap 제외 |\n|---|---|---|\n");
		RetrievalMetrics all = metrics.retrieval();
		RetrievalMetrics baseline = metrics.retrievalExcludingKnownGaps();
		row(out, "평가 문항 수", all.evaluatedCases() + "", baseline.evaluatedCases() + "");
		row(out, "Hit@1", format(all.hitAt1()), format(baseline.hitAt1()));
		row(out, "Hit@K", format(all.hitAtK()), format(baseline.hitAtK()));
		row(out, "MRR", format(all.mrr()), format(baseline.mrr()));
		row(out, "Recall@K (근거 그룹 기준)", format(all.recallAtK()), format(baseline.recallAtK()));
		row(out, "판독 불가 chunk 비율", format(all.unreadableChunkRate())
				+ " (" + all.unreadableChunks() + "/" + all.retrievedChunks() + ")", "");
		out.append("\n정답 chunk를 Top-K 안에서 찾지 못한 문항: ").append(idList(all.missedCaseIds())).append("\n\n");

		out.append("## 조건 해석과 결정\n\n| 지표 | 값 |\n|---|---|\n");
		row(out, "조건 해석 정확도", format(metrics.filter().accuracy())
				+ " (" + metrics.filter().correctCases() + "/" + metrics.filter().evaluatedCases() + ")");
		row(out, "조건 해석 실패", idList(metrics.filter().failedCaseIds()));
		row(out, "추가 질문(clarification) 성공률", format(metrics.decisions().clarificationSuccessRate()));
		row(out, "필터 충돌 감지 성공률", format(metrics.decisions().filterConflictSuccessRate()));
		row(out, "기대하지 않은 추가 질문", idList(metrics.decisions().unexpectedClarificationCaseIds()));
		out.append('\n');

		GenerationMetrics generation = metrics.generation();
		if (generation != null) {
			out.append("## 답변 생성\n\n검색 지표는 문서·페이지 중첩, 인용 유효성은 출처 존재 여부입니다. 답변의 의미적 정확도는 별도 원문 검토가 필요합니다.\n\n| 지표 | 값 |\n|---|---|\n");
			var factChecks = report.cases().stream().filter(c -> c.generation() != null).flatMap(c -> c.generation().factChecks().stream()).toList();
			row(out, "사실 검사 통과 (대상·항목·범위·값·단위)", factChecks.isEmpty() ? "미설정" : factChecks.stream().filter(CaseResult.FactCheck::passed).count() + "/" + factChecks.size());
			var usage = report.cases().stream().filter(c -> c.generation() != null && c.generation().metrics() != null).map(c -> c.generation().metrics()).toList();
			row(out, "기록된 생성 입력 / 출력 토큰", usage.stream().mapToLong(m -> m.inputTokens() == null ? 0 : m.inputTokens()).sum() + " / " + usage.stream().mapToLong(m -> m.outputTokens() == null ? 0 : m.outputTokens()).sum());
			row(out, "토큰 기록 문항 수", usage.stream().filter(m -> m.inputTokens() != null && m.outputTokens() != null).count() + " (미제공은 합계에서 제외)");
			row(out, "상태 정확도", format(generation.statusAccuracy()));
			row(out, "상태 불일치", idList(generation.statusFailedCaseIds()));
			row(out, "핵심어 충족률", format(generation.keywordAccuracy()));
			row(out, "핵심어 미충족", idList(generation.keywordFailedCaseIds()));
			row(out, "반환 출처 수 / 존재하지 않는 출처", generation.returnedSources() + " / " + generation.invalidSources());
			row(out, "인용 유효성", format(generation.citationValidity()));
			row(out, "출처 정확도 (반환 출처 중 정답 비율 평균)", format(generation.sourcePrecision()));
			row(out, "근거 없음 거부 성공률", format(generation.refusalSuccessRate()));
			row(out, "답할 수 있는 질문의 잘못된 거부율", format(generation.falseRefusalRate()));
			row(out, "금지 문구 포함", idList(generation.forbiddenPhraseCaseIds()));
			row(out, "답변 형식 위반", idList(generation.formatViolationCaseIds()));
			row(out, "오류", idList(generation.errorCaseIds()));
			out.append('\n');
		}

		out.append("## 점수 분포 (임계값 조정용)\n\n| 구분 | 개수 | 최소 | 중앙값 | 최대 |\n|---|---|---|---|---|\n");
		summaryRow(out, "첫 정답 chunk 점수", metrics.scores().firstRelevantScores());
		summaryRow(out, "근거 없음 문항의 최고 점수", metrics.scores().noAnswerTopScores());
		out.append('\n');

		EvaluationMetrics.LatencyMetrics latency = metrics.latency();
		out.append("## 지연 시간 (ms)\n\n| 단계 | p50 | p95 |\n|---|---|---|\n");
		row(out, "질문 embedding", value(latency.embeddingP50Millis()), value(latency.embeddingP95Millis()));
		row(out, "vector search", value(latency.searchP50Millis()), value(latency.searchP95Millis()));
		if (generation != null) {
			row(out, "chat 전체 (최대 " + value(latency.chatMaxMillis()) + ")",
					value(latency.chatP50Millis()), value(latency.chatP95Millis()));
		}
		out.append('\n');

		out.append("## 문항별 결과\n\n| 문항 | 분류 | 조건 | 첫 정답 순위 | Recall | 최고 점수 | 상태 (기대 → 실제) | 핵심어 |\n")
				.append("|---|---|---|---|---|---|---|---|\n");
		for (CaseResult result : report.cases()) {
			RetrievalResult retrieval = result.retrieval();
			GenerationResult answer = result.generation();
			out.append("| ").append(result.id()).append(result.knownGap() ? " ⚠" : "")
					.append(" | ").append(result.category())
					.append(" | ").append(mark(result.criteriaCorrect()))
					.append(" | ").append(retrieval == null || !retrieval.hasExpectedSources() ? "-"
							: retrieval.firstRelevantRank() == null ? "✗" : retrieval.firstRelevantRank().toString())
					.append(" | ").append(retrieval == null ? "-" : format(retrieval.groupRecall()))
					.append(" | ").append(retrieval == null ? "-" : format(retrieval.topScore()))
					.append(" | ").append(result.expectedStatus()).append(" → ").append(actualStatus(result))
					.append(" | ").append(keywordMark(result))
					.append(" |\n");
		}
		out.append("\n⚠ = known-gap 문항 (현재 코드가 아직 만족하지 못하는 목표 동작)\n\n");

		out.append("## 문항별 상세\n\n");
		for (CaseResult result : report.cases()) {
			appendDetail(out, result);
		}
		return out.toString();
	}

	private void appendDetail(StringBuilder out, CaseResult result) {
		out.append("### ").append(result.id()).append("\n\n");
		out.append("- 질문: ").append(result.question()).append('\n');
		if (result.criteriaError() != null) {
			out.append("- 조건 해석: ").append(result.criteriaError()).append('\n');
		}
		else if (result.criteria() != null) {
			CaseResult.ResolvedCriteria criteria = result.criteria();
			out.append("- 조건 해석: 학과=").append(criteria.department())
					.append(", 입학년도=").append(criteria.admissionYear())
					.append(", 학년도=").append(criteria.academicYear())
					.append(", 문서유형=").append(criteria.documentTypes()).append('\n');
		}
		RetrievalResult retrieval = result.retrieval();
		if (retrieval != null) {
			if (retrieval.error() != null) {
				out.append("- 검색 오류: ").append(retrieval.error()).append('\n');
			}
			for (RetrievedChunkResult chunk : retrieval.chunks()) {
				out.append("  ").append(chunk.rank()).append(". ")
						.append(chunk.relevant() ? "✅ " : "")
						.append(chunk.unreadable() ? "🚫판독불가 " : "")
						.append(chunk.document()).append(" p").append(pages(chunk.pageStart(), chunk.pageEnd()))
						.append(" (score ").append(format(chunk.score())).append(", chunk ").append(chunk.chunkId())
						.append(")\n");
			}
		}
		GenerationResult generation = result.generation();
		if (generation != null) {
			out.append("- 상태: ").append(generation.status()).append(generation.statusCorrect() ? "" : " ❌").append('\n');
			if (generation.error() != null) {
				out.append("- 오류: ").append(generation.error()).append('\n');
			}
			if (generation.answer() != null) {
				out.append("- 답변: ").append(preview(generation.answer())).append('\n');
			}
			if (!generation.sources().isEmpty()) {
				out.append("- 출처: ").append(generation.sources().stream()
						.map(this::sourceLabel)
						.collect(Collectors.joining(", "))).append('\n');
			}
			if (!generation.missingKeywords().isEmpty()) {
				out.append("- 누락 핵심어: ").append(generation.missingKeywords()).append('\n');
			}
			if (!generation.forbiddenPhrasesFound().isEmpty()) {
				out.append("- 금지 문구: ").append(generation.forbiddenPhrasesFound()).append('\n');
			}
			if (!generation.formatViolations().isEmpty()) {
				out.append("- 형식 위반: ").append(generation.formatViolations()).append('\n');
			}
		}
		out.append('\n');
	}

	private String sourceLabel(AnswerSourceResult source) {
		String label = source.document() + " p" + pages(source.pageStart(), source.pageEnd());
		if (!source.exists()) {
			return label + " (존재하지 않음)";
		}
		if (Boolean.TRUE.equals(source.relevant())) {
			return label + " ✅";
		}
		return label;
	}

	private static String actualStatus(CaseResult result) {
		if (result.generation() != null) {
			return result.generation().status() + (result.generation().statusCorrect() ? "" : " ❌");
		}
		if (result.deterministicStatus() != null) {
			boolean correct = result.acceptableStatuses().contains(result.deterministicStatus());
			return result.deterministicStatus() + (correct ? "" : " ❌");
		}
		return "(생성 단계 필요)";
	}

	private static String keywordMark(CaseResult result) {
		if (result.generation() == null || result.expectedKeywords().isEmpty()) {
			return "-";
		}
		boolean passed = result.generation().status() == OutcomeStatus.ANSWERED
				&& result.generation().missingKeywords().isEmpty();
		return passed ? "✅" : "❌";
	}

	private static void row(StringBuilder out, String... cells) {
		out.append("| ").append(String.join(" | ", cells)).append(" |\n");
	}

	private static void summaryRow(StringBuilder out, String label, Summary summary) {
		row(out, label, summary.count() + "", format(summary.min()), format(summary.median()), format(summary.max()));
	}

	private static String mark(Boolean value) {
		return value == null ? "-" : value ? "✅" : "❌";
	}

	private static String idList(List<String> ids) {
		return ids.isEmpty() ? "없음" : ids.stream().map(id -> "`" + id + "`").collect(Collectors.joining(", "));
	}

	private static String value(Long value) {
		return value == null ? "-" : value.toString();
	}

	private static String pages(int start, int end) {
		return start == end ? Integer.toString(start) : start + "-" + end;
	}

	private static String preview(String answer) {
		String flattened = answer.replaceAll("\\s+", " ").trim();
		return flattened.length() <= ANSWER_PREVIEW_LENGTH
				? flattened
				: flattened.substring(0, ANSWER_PREVIEW_LENGTH) + "…";
	}
}
