package com.hanshin.hsu_guide.evaluation;

import com.hanshin.hsu_guide.HsuGuideApplication;
import com.hanshin.hsu_guide.evaluation.EvaluationReport.DatasetInfo;
import com.hanshin.hsu_guide.evaluation.EvaluationReport.DocumentInventory;
import com.hanshin.hsu_guide.evaluation.EvaluationReport.GitInfo;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.context.ConfigurableApplicationContext;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Command-line entry point for {@code ./gradlew ragEvaluation}.
 *
 * <p>Arguments: {@code --mode=retrieval|full}, {@code --dataset=<path>} (defaults to the bundled
 * hsu-rag-eval.yaml) and {@code --output=<directory>}.
 */
public final class RagEvaluationApplication {

	private static final String BUNDLED_DATASET = "hsu-rag-eval.yaml";
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private RagEvaluationApplication() {
	}

	public static void main(String[] args) throws IOException {
		Map<String, String> options = parseOptions(args);
		EvaluationMode mode = EvaluationMode.parse(options.getOrDefault("mode", "retrieval"));
		Path output = Path.of(options.getOrDefault("output", "../docs/evaluation/results"));
		String datasetSource = options.getOrDefault("dataset", "classpath:" + BUNDLED_DATASET);

		EvaluationDatasetLoader loader = new EvaluationDatasetLoader();
		EvaluationDataset dataset = loader.load(readDataset(datasetSource));

		SpringApplication application = new SpringApplication(HsuGuideApplication.class);
		application.setWebApplicationType(WebApplicationType.NONE);
		application.setBannerMode(Banner.Mode.OFF);
		application.setLogStartupInfo(false);
		application.setDefaultProperties(Map.of("logging.level.root", "WARN"));

		OffsetDateTime startedAt = OffsetDateTime.now(SEOUL);
		long started = System.nanoTime();
		try (ConfigurableApplicationContext context = application.run()) {
			RagEvaluationRunner runner = RagEvaluationRunner.from(context);
			List<DocumentInventory> documents = runner.documents();
			Set<String> readyDocuments = documents.stream()
					.filter(document -> "READY".equals(document.status()))
					.map(DocumentInventory::title)
					.collect(Collectors.toSet());
			loader.requireKnownDocuments(dataset, readyDocuments);

			System.out.printf("RAG evaluation: mode=%s, cases=%d, documents=%d%n",
					mode, dataset.cases().size(), readyDocuments.size());
			List<CaseResult> results = runner.run(dataset, mode, System.out);
			EvaluationMetrics metrics = EvaluationMetrics.compute(results);

			EvaluationReport report = new EvaluationReport(
					startedAt.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")),
					startedAt.toString(),
					(System.nanoTime() - started) / 1_000_000,
					mode,
					gitInfo(),
					new DatasetInfo(datasetSource, dataset.version(), dataset.sha256(), dataset.cases().size()),
					runner.configuration(),
					documents,
					metrics,
					EvaluationReport.qualityGates(metrics),
					results);
			List<Path> files = new EvaluationReportWriter().write(report, output);
			printSummary(report, files);
		}
	}

	private static byte[] readDataset(String source) throws IOException {
		if (source.startsWith("classpath:")) {
			String resource = source.substring("classpath:".length());
			try (InputStream input = RagEvaluationApplication.class.getClassLoader().getResourceAsStream(resource)) {
				if (input == null) {
					throw new IllegalArgumentException("Dataset resource not found: " + resource);
				}
				return input.readAllBytes();
			}
		}
		return Files.readAllBytes(Path.of(source));
	}

	private static Map<String, String> parseOptions(String[] args) {
		return Arrays.stream(args)
				.filter(arg -> arg.startsWith("--") && arg.contains("="))
				.map(arg -> arg.substring(2).split("=", 2))
				.filter(pair -> !pair[1].isBlank())
				.collect(Collectors.toMap(pair -> pair[0], pair -> pair[1], (first, second) -> second));
	}

	private static GitInfo gitInfo() {
		String commit = git("rev-parse", "--short", "HEAD");
		String status = git("status", "--porcelain");
		return new GitInfo(commit == null ? "unknown" : commit, status == null ? null : !status.isBlank());
	}

	private static String git(String... arguments) {
		try {
			List<String> command = new ArrayList<>(List.of("git"));
			command.addAll(List.of(arguments));
			Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
			String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
			return process.waitFor() == 0 ? output : null;
		}
		catch (IOException exception) {
			return null;
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			return null;
		}
	}

	private static void printSummary(EvaluationReport report, List<Path> files) {
		EvaluationMetrics metrics = report.metrics();
		System.out.println();
		System.out.printf("Retrieval  Hit@1=%s  Hit@K=%s  MRR=%s  Recall@K=%s  unreadable=%s%n",
				EvaluationReport.format(metrics.retrieval().hitAt1()),
				EvaluationReport.format(metrics.retrieval().hitAtK()),
				EvaluationReport.format(metrics.retrieval().mrr()),
				EvaluationReport.format(metrics.retrieval().recallAtK()),
				EvaluationReport.format(metrics.retrieval().unreadableChunkRate()));
		System.out.printf("Criteria   accuracy=%s  failed=%s%n",
				EvaluationReport.format(metrics.filter().accuracy()), metrics.filter().failedCaseIds());
		if (metrics.generation() != null) {
			System.out.printf("Generation status=%s  keywords=%s  citationValidity=%s  refusal=%s  forbidden=%s  format=%s%n",
					EvaluationReport.format(metrics.generation().statusAccuracy()),
					EvaluationReport.format(metrics.generation().keywordAccuracy()),
					EvaluationReport.format(metrics.generation().citationValidity()),
					EvaluationReport.format(metrics.generation().refusalSuccessRate()),
					metrics.generation().forbiddenPhraseCaseIds(),
					metrics.generation().formatViolationCaseIds());
		}
		for (EvaluationReport.QualityGate gate : report.qualityGates()) {
			System.out.printf("Gate       %-28s %s (target %s)%n",
					gate.name(), gate.passed() == null ? "-" : gate.passed() ? "PASS" : "FAIL", gate.target());
		}
		files.forEach(file -> System.out.println("Wrote " + file.toAbsolutePath().normalize()));
	}
}
