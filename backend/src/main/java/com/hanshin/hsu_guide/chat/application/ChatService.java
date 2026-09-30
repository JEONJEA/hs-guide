package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.QueryCriteria;
import com.hanshin.hsu_guide.retrieval.QueryFilterResolver;
import com.hanshin.hsu_guide.retrieval.QueryFilters;
import com.hanshin.hsu_guide.retrieval.RetrievalProperties;
import com.hanshin.hsu_guide.retrieval.RetrievalResponse;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ChatService {

	public static final String INSUFFICIENT_ANSWER = "등록된 한신대학교 문서에서 확인할 수 없습니다.";

	private final QueryFilterResolver filterResolver;
	private final ClarificationPolicy clarificationPolicy;
	private final com.hanshin.hsu_guide.retrieval.RetrievalService retrievalService;
	private final GroundedAnswerGenerator answerGenerator;
	private final CitationValidator citationValidator;
	private final RetrievalProperties retrievalProperties;
	private final Clock clock;

	public ChatService(
			QueryFilterResolver filterResolver,
			ClarificationPolicy clarificationPolicy,
			com.hanshin.hsu_guide.retrieval.RetrievalService retrievalService,
			GroundedAnswerGenerator answerGenerator,
			CitationValidator citationValidator,
			RetrievalProperties retrievalProperties,
			Clock clock) {
		this.filterResolver = filterResolver;
		this.clarificationPolicy = clarificationPolicy;
		this.retrievalService = retrievalService;
		this.answerGenerator = answerGenerator;
		this.citationValidator = citationValidator;
		this.retrievalProperties = retrievalProperties;
		this.clock = clock;
	}

	public ChatOutcome answer(String question, QueryFilters filters) {
		QueryCriteria criteria = withReferenceDate(filterResolver.resolve(question, filters));
		var clarification = clarificationPolicy.clarificationFor(criteria);
		if (clarification.isPresent()) {
			return new ChatOutcome(
					clarification.get(),
					ChatStatus.NEEDS_CLARIFICATION,
					List.of(),
					new RetrievalSummary(retrievalProperties.topK(), 0));
		}

		RetrievalResponse retrieval = retrievalService.retrieve(question, criteria);
		if (retrieval.chunks().isEmpty()) {
			return insufficient(retrieval.topK(), 0);
		}

		GroundedContext context = GroundedContext.from(retrieval.chunks());
		AnswerDraft draft;
		try {
			draft = answerGenerator.generate(question, context);
		}
		catch (InvalidAnswerDraftException exception) {
			return insufficient(retrieval.topK(), retrieval.chunks().size());
		}
		if (draft == null || draft.decision() == AnswerDecision.INSUFFICIENT_EVIDENCE) {
			return insufficient(retrieval.topK(), retrieval.chunks().size());
		}

		CitationValidation validation = citationValidator.validateAnswered(draft, context);
		if (!validation.valid()) {
			return insufficient(retrieval.topK(), retrieval.chunks().size());
		}

		return new ChatOutcome(
				validation.answer(),
				ChatStatus.ANSWERED,
				toAnswerSources(validation.citedSources()),
				new RetrievalSummary(retrieval.topK(), retrieval.chunks().size()));
	}

	private QueryCriteria withReferenceDate(QueryCriteria criteria) {
		if (criteria.referenceDate() != null) {
			return criteria;
		}
		return new QueryCriteria(
				criteria.department(),
				criteria.admissionYear(),
				criteria.academicYear(),
				criteria.documentTypes(),
				LocalDate.now(clock));
	}

	private ChatOutcome insufficient(int topK, int returnedChunkCount) {
		return new ChatOutcome(
				INSUFFICIENT_ANSWER,
				ChatStatus.INSUFFICIENT_EVIDENCE,
				List.of(),
				new RetrievalSummary(topK, returnedChunkCount));
	}

	private List<AnswerSource> toAnswerSources(List<GroundedSource> citedSources) {
		Map<SourceKey, AnswerSource> unique = new LinkedHashMap<>();
		for (GroundedSource citedSource : citedSources) {
			var chunk = citedSource.chunk();
			SourceKey key = new SourceKey(chunk.documentId(), chunk.pageStart(), chunk.pageEnd());
			unique.putIfAbsent(key, new AnswerSource(
					chunk.documentTitle(),
					chunk.pageStart(),
					chunk.pageEnd(),
					chunk.sourceUrl()));
		}
		return List.copyOf(unique.values());
	}

	private record SourceKey(long documentId, int pageStart, int pageEnd) {
	}
}
