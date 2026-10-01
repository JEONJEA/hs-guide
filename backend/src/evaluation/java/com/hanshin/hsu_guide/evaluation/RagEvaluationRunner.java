package com.hanshin.hsu_guide.evaluation;

import com.hanshin.hsu_guide.chat.application.AnswerSource;
import com.hanshin.hsu_guide.chat.application.ChatOutcome;
import com.hanshin.hsu_guide.chat.application.ChatService;
import com.hanshin.hsu_guide.chat.application.FollowUp;
import com.hanshin.hsu_guide.chat.application.PreparedQuestion;
import com.hanshin.hsu_guide.evaluation.CaseResult.AnswerSourceResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.GenerationResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.ResolvedCriteria;
import com.hanshin.hsu_guide.evaluation.CaseResult.RetrievalResult;
import com.hanshin.hsu_guide.evaluation.CaseResult.RetrievedChunkResult;
import com.hanshin.hsu_guide.evaluation.EvaluationReport.DocumentInventory;
import com.hanshin.hsu_guide.evaluation.EvaluationReport.RunConfiguration;
import com.hanshin.hsu_guide.ingestion.chunk.ChunkingProperties;
import com.hanshin.hsu_guide.retrieval.QueryCriteria;
import com.hanshin.hsu_guide.retrieval.QueryEmbeddingClient;
import com.hanshin.hsu_guide.retrieval.QueryFilterConflictException;
import com.hanshin.hsu_guide.retrieval.QueryFilters;
import com.hanshin.hsu_guide.retrieval.RetrievalProperties;
import com.hanshin.hsu_guide.retrieval.RetrievedChunk;
import com.hanshin.hsu_guide.retrieval.VectorSearchStore;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.IntStream;

/**
 * Runs the evaluation dataset against the real application beans: the chat service's question
 * preparation (conditions and clarification), the query embedding adapter, pgvector search and, in
 * full mode, the complete chat flow.
 */
public final class RagEvaluationRunner {

	private final QueryEmbeddingClient embeddingClient;
	private final VectorSearchStore searchStore;
	private final RetrievalProperties retrievalProperties;
	private final ChunkingProperties chunkingProperties;
	private final ChatService chatService;
	private final JdbcTemplate jdbcTemplate;
	private final Environment environment;

	private RagEvaluationRunner(ApplicationContext context) {
		this.embeddingClient = context.getBean(QueryEmbeddingClient.class);
		this.searchStore = context.getBean(VectorSearchStore.class);
		this.retrievalProperties = context.getBean(RetrievalProperties.class);
		this.chunkingProperties = context.getBean(ChunkingProperties.class);
		this.chatService = context.getBean(ChatService.class);
		this.jdbcTemplate = context.getBean(JdbcTemplate.class);
		this.environment = context.getEnvironment();
	}

	public static RagEvaluationRunner from(ApplicationContext context) {
		return new RagEvaluationRunner(context);
	}

	public RunConfiguration configuration() {
		return new RunConfiguration(
				environment.getProperty("spring.ai.openai.chat.model"),
				environment.getProperty("spring.ai.openai.embedding.model"),
				environment.getRequiredProperty("hsu.embedding.dimensions", Integer.class),
				retrievalProperties.topK(),
				retrievalProperties.minScore(),
				chunkingProperties.maxTokens(),
				chunkingProperties.overlapTokens(),
				chunkingProperties.algorithmVersion(),
				"문항별 generation.metrics의 inputTokens/outputTokens (null은 공급자 미제공)");
	}

	public List<DocumentInventory> documents() {
		return jdbcTemplate.query("""
				SELECT d.id, d.title, d.document_type, d.status, d.page_count, d.academic_year,
				       d.admission_year_from, d.admission_year_to, count(c.id) AS chunk_count
				FROM documents d
				LEFT JOIN document_chunks c ON c.document_id = d.id
				GROUP BY d.id
				ORDER BY d.id
				""", (resultSet, rowNumber) -> new DocumentInventory(
				resultSet.getLong("id"),
				resultSet.getString("title"),
				resultSet.getString("document_type"),
				resultSet.getString("status"),
				resultSet.getObject("page_count", Integer.class),
				resultSet.getInt("chunk_count"),
				resultSet.getObject("academic_year", Integer.class),
				resultSet.getObject("admission_year_from", Integer.class),
				resultSet.getObject("admission_year_to", Integer.class)));
	}

	public List<CaseResult> run(EvaluationDataset dataset, EvaluationMode mode, PrintStream progress) {
		Set<SourceLocation> storedLocations = storedChunkLocations();
		List<CaseResult> results = new ArrayList<>(dataset.cases().size());
		int total = dataset.cases().size();
		for (int index = 0; index < total; index++) {
			EvaluationCase evaluationCase = dataset.cases().get(index);
			CaseResult result = runCase(evaluationCase, mode, storedLocations);
			results.add(result);
			progress.printf("[%2d/%d] %-36s %s%n", index + 1, total, evaluationCase.id(), progressLabel(result));
		}
		return results;
	}

	private CaseResult runCase(EvaluationCase evaluationCase, EvaluationMode mode, Set<SourceLocation> storedLocations) {
		QueryCriteria criteria = null;
		String searchQuestion = null;
		String criteriaError = null;
		OutcomeStatus deterministicStatus = null;
		try {
			PreparedQuestion prepared = chatService.prepare(
					evaluationCase.question(),
					evaluationCase.filters().toQueryFilters(),
					null);
			for (String followUp : evaluationCase.turns()) {
				if (!prepared.needsClarification()) break;
				prepared = chatService.prepare(
						followUp,
						QueryFilters.empty(),
						new FollowUp(prepared.originalQuestion(), withoutReferenceDate(prepared.criteria())));
			}
			criteria = prepared.criteria();
			searchQuestion = prepared.searchQuestion();
			if (prepared.needsClarification()) {
				deterministicStatus = OutcomeStatus.NEEDS_CLARIFICATION;
			}
		}
		catch (QueryFilterConflictException exception) {
			criteriaError = "FILTER_CONFLICT(" + exception.field() + "): " + exception.getMessage();
			deterministicStatus = OutcomeStatus.FILTER_CONFLICT;
		}

		Boolean criteriaCorrect = null;
		if (evaluationCase.expectedStatus() == OutcomeStatus.FILTER_CONFLICT) {
			criteriaCorrect = deterministicStatus == OutcomeStatus.FILTER_CONFLICT;
		}
		else if (evaluationCase.expectedCriteria() != null) {
			criteriaCorrect = criteria != null && evaluationCase.expectedCriteria().matches(criteria);
		}

		RetrievalResult retrieval = criteria == null ? null : retrieve(evaluationCase, searchQuestion, criteria);
		GenerationResult generation = mode == EvaluationMode.FULL
				? generate(evaluationCase, storedLocations)
				: null;

		return new CaseResult(
				evaluationCase.id(),
				evaluationCase.category(),
				evaluationCase.question() + (evaluationCase.turns().isEmpty() ? "" : " → " + String.join(" → ", evaluationCase.turns())),
				evaluationCase.tags(),
				evaluationCase.knownGap(),
				evaluationCase.expectedStatus(),
				List.copyOf(evaluationCase.acceptableStatuses()),
				evaluationCase.expectedKeywords(),
				criteria == null ? null : resolved(criteria),
				criteriaError,
				criteriaCorrect,
				deterministicStatus,
				retrieval,
				generation);
	}

	private RetrievalResult retrieve(EvaluationCase evaluationCase, String searchQuestion, QueryCriteria criteria) {
		List<ExpectedSource> expected = evaluationCase.expectedSources();
		boolean hasExpectedSources = !expected.isEmpty();
		long started = System.nanoTime();
		float[] embedding;
		try {
			embedding = embeddingClient.embed(searchQuestion);
		}
		catch (RuntimeException exception) {
			return new RetrievalResult(List.of(), hasExpectedSources, null, hasExpectedSources ? 0.0 : null,
					0, 0, describe(exception));
		}
		long embedded = System.nanoTime();
		List<RetrievedChunk> chunks;
		try {
			chunks = searchStore.search(
					criteria,
					embedding,
					retrievalProperties.topK(),
					retrievalProperties.minScore());
		}
		catch (RuntimeException exception) {
			return new RetrievalResult(List.of(), hasExpectedSources, null, hasExpectedSources ? 0.0 : null,
					millis(started, embedded), 0, describe(exception));
		}
		long searched = System.nanoTime();

		List<SourceLocation> locations = chunks.stream().map(RagEvaluationRunner::location).toList();
		List<RetrievedChunkResult> chunkResults = IntStream.range(0, chunks.size())
				.mapToObj(index -> {
					RetrievedChunk chunk = chunks.get(index);
					return new RetrievedChunkResult(
							index + 1,
							chunk.chunkId(),
							chunk.documentTitle(),
							chunk.pageStart(),
							chunk.pageEnd(),
							chunk.score(),
							EvaluationScoring.isRelevant(locations.get(index), expected),
							EvaluationScoring.isUnreadable(chunk.content()));
				})
				.toList();
		return new RetrievalResult(
				chunkResults,
				hasExpectedSources,
				EvaluationScoring.firstRelevantRank(locations, expected),
				EvaluationScoring.groupRecall(locations, expected),
				millis(started, embedded),
				millis(embedded, searched),
				null);
	}

	private GenerationResult generate(EvaluationCase evaluationCase, Set<SourceLocation> storedLocations) {
		long started = System.nanoTime();
		ChatOutcome outcome;
		try {
			outcome = chatService.answer(evaluationCase.question(), evaluationCase.filters().toQueryFilters());
			// A two-turn case answers the clarification the way a chat client would.
			for (String followUp : evaluationCase.turns()) {
				if (outcome.clarification() == null) break;
				outcome = chatService.answer(
						followUp,
						QueryFilters.empty(),
						new FollowUp(
								outcome.clarification().originalQuestion(),
								outcome.clarification().resolvedFilters()));
			}
		}
		catch (QueryFilterConflictException exception) {
			return generationWithoutAnswer(evaluationCase, OutcomeStatus.FILTER_CONFLICT, started, null);
		}
		catch (RuntimeException exception) {
			return generationWithoutAnswer(evaluationCase, OutcomeStatus.ERROR, started, describe(exception));
		}
		long latency = millis(started, System.nanoTime());

		OutcomeStatus status = OutcomeStatus.valueOf(outcome.status().name());
		List<ExpectedSource> expected = evaluationCase.expectedSources();
		List<AnswerSourceResult> sources = outcome.sources().stream()
				.map(source -> answerSource(source, expected, storedLocations))
				.toList();
		String finalAnswer = outcome.answer();
		return new GenerationResult(
				status,
				evaluationCase.acceptableStatuses().contains(status),
				finalAnswer,
				sources,
				status == OutcomeStatus.ANSWERED
						? EvaluationScoring.missingKeywords(outcome.answer(), evaluationCase.expectedKeywords())
						: List.of(),
				EvaluationScoring.forbiddenPhrasesFound(outcome.answer(), evaluationCase.forbiddenPhrases()),
				latency,
				null,
				evaluationCase.expectedFacts().stream().map(fact -> new CaseResult.FactCheck(fact.label(), status == OutcomeStatus.ANSWERED && fact.matches(finalAnswer))).toList(),
				outcome.metrics());
	}

	private GenerationResult generationWithoutAnswer(
			EvaluationCase evaluationCase,
			OutcomeStatus status,
			long started,
			String error) {
		return new GenerationResult(
				status,
				evaluationCase.acceptableStatuses().contains(status),
				null,
				List.of(),
				List.of(),
				List.of(),
				millis(started, System.nanoTime()),
				error, evaluationCase.expectedFacts().stream().map(fact -> new CaseResult.FactCheck(fact.label(), false)).toList(), null);
	}

	private AnswerSourceResult answerSource(
			AnswerSource source,
			List<ExpectedSource> expected,
			Set<SourceLocation> storedLocations) {
		SourceLocation location = new SourceLocation(source.document(), source.pageStart(), source.pageEnd());
		return new AnswerSourceResult(
				source.document(),
				source.pageStart(),
				source.pageEnd(),
				source.sourceUrl(),
				storedLocations.contains(location),
				expected.isEmpty() ? null : EvaluationScoring.isRelevant(location, expected));
	}

	/** Every (document, page range) that a READY chunk actually covers, used to trace returned sources. */
	private Set<SourceLocation> storedChunkLocations() {
		return new HashSet<>(jdbcTemplate.query("""
				SELECT DISTINCT d.title, c.page_start, c.page_end
				FROM document_chunks c
				JOIN documents d ON d.id = c.document_id
				WHERE d.status = 'READY'
				""", (resultSet, rowNumber) -> new SourceLocation(
				resultSet.getString("title"),
				resultSet.getInt("page_start"),
				resultSet.getInt("page_end"))));
	}

	/** The clarification state carries filters only; the reference date is set again on the next turn. */
	private static QueryFilters withoutReferenceDate(QueryCriteria criteria) {
		return new QueryFilters(
				criteria.department(),
				criteria.admissionYear(),
				criteria.academicYear(),
				criteria.documentTypes(),
				null);
	}

	private static ResolvedCriteria resolved(QueryCriteria criteria) {
		return new ResolvedCriteria(
				criteria.department(),
				criteria.admissionYear(),
				criteria.academicYear(),
				criteria.documentTypes().stream().map(Enum::name).toList(),
				criteria.referenceDate() == null ? null : criteria.referenceDate().toString());
	}

	private static SourceLocation location(RetrievedChunk chunk) {
		return new SourceLocation(chunk.documentTitle(), chunk.pageStart(), chunk.pageEnd());
	}

	private static long millis(long startNanos, long endNanos) {
		return (endNanos - startNanos) / 1_000_000;
	}

	private static String describe(RuntimeException exception) {
		return exception.getClass().getSimpleName() + ": " + exception.getMessage();
	}

	private static String progressLabel(CaseResult result) {
		StringBuilder label = new StringBuilder();
		Consumer<String> add = part -> label.append(label.isEmpty() ? "" : "  ").append(part);
		if (result.criteriaCorrect() != null) {
			add.accept("criteria=" + (result.criteriaCorrect() ? "ok" : "WRONG"));
		}
		RetrievalResult retrieval = result.retrieval();
		if (retrieval != null && retrieval.error() != null) {
			add.accept("retrieval-error");
		}
		else if (retrieval != null && retrieval.hasExpectedSources()) {
			add.accept("rank=" + (retrieval.firstRelevantRank() == null ? "miss" : retrieval.firstRelevantRank()));
		}
		if (result.generation() != null) {
			add.accept("status=" + result.generation().status() + (result.generation().statusCorrect() ? "" : "(!)"));
		}
		else if (result.deterministicStatus() != null) {
			add.accept("decision=" + result.deterministicStatus());
		}
		return label.toString();
	}
}
