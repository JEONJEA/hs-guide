package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.retrieval.QueryCriteria;
import com.hanshin.hsu_guide.retrieval.QueryFilterResolver;
import com.hanshin.hsu_guide.retrieval.QueryFilters;
import com.hanshin.hsu_guide.retrieval.RetrievalProperties;
import com.hanshin.hsu_guide.retrieval.RetrievalResponse;
import com.hanshin.hsu_guide.link.application.OfficialLinkService;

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
	private final AttendanceAssistant attendanceAssistant;
	private final OfficialLinkService officialLinkService;

	public ChatService(
			QueryFilterResolver filterResolver,
			ClarificationPolicy clarificationPolicy,
			com.hanshin.hsu_guide.retrieval.RetrievalService retrievalService,
			GroundedAnswerGenerator answerGenerator,
			CitationValidator citationValidator,
			RetrievalProperties retrievalProperties,
			Clock clock) {
		this(filterResolver, clarificationPolicy, retrievalService, answerGenerator, citationValidator,
				retrievalProperties, clock, null);
	}

	public ChatService(QueryFilterResolver filterResolver, ClarificationPolicy clarificationPolicy,
			com.hanshin.hsu_guide.retrieval.RetrievalService retrievalService,
			GroundedAnswerGenerator answerGenerator, CitationValidator citationValidator,
			RetrievalProperties retrievalProperties, Clock clock, AttendanceAssistant attendanceAssistant) {
		this(filterResolver, clarificationPolicy, retrievalService, answerGenerator, citationValidator,
				retrievalProperties, clock, attendanceAssistant, null);
	}

	public ChatService(QueryFilterResolver filterResolver, ClarificationPolicy clarificationPolicy,
			com.hanshin.hsu_guide.retrieval.RetrievalService retrievalService,
			GroundedAnswerGenerator answerGenerator, CitationValidator citationValidator,
			RetrievalProperties retrievalProperties, Clock clock, AttendanceAssistant attendanceAssistant,
			OfficialLinkService officialLinkService) {
		this.filterResolver = filterResolver;
		this.clarificationPolicy = clarificationPolicy;
		this.retrievalService = retrievalService;
		this.answerGenerator = answerGenerator;
		this.citationValidator = citationValidator;
		this.retrievalProperties = retrievalProperties;
		this.clock = clock;
		this.attendanceAssistant = attendanceAssistant;
		this.officialLinkService = officialLinkService;
	}

	public ChatOutcome answer(String question, QueryFilters filters) {
		return answer(question, filters, null);
	}

	public ChatOutcome answer(String question, QueryFilters filters, FollowUp followUp) {
		if (officialLinkService != null) {
			ChatOutcome linkAnswer = officialLinkService.tryAnswer(question, followUp);
			if (linkAnswer != null) return linkAnswer;
		}
		ChatOutcome outcome = answerContent(question, filters, followUp);
		if (officialLinkService == null) return outcome;
		String linkQuestion = question;
		if (followUp != null && (statesCondition(filterResolver.resolve(question, filters))
				|| followUp.missingFields().contains(AttendanceAssistant.WEEKLY_SESSIONS))) {
			linkQuestion = followUp.originalQuestion() + "\n" + question;
		}
		return outcome.withLinks(officialLinkService.relatedLinks(linkQuestion));
	}

	private ChatOutcome answerContent(String question, QueryFilters filters, FollowUp followUp) {
		if (attendanceAssistant != null) {
			ChatOutcome attendance = attendanceAssistant.tryAnswer(question, filters, followUp);
			if (attendance != null) return attendance;
		}
		PreparedQuestion prepared = prepare(question, filters, followUp);
		if (prepared.needsClarification()) {
			return new ChatOutcome(
					prepared.clarification().message(),
					ChatStatus.NEEDS_CLARIFICATION,
					List.of(),
					new RetrievalSummary(retrievalProperties.topK(), 0),
					new ClarificationState(
							prepared.originalQuestion(),
							prepared.clarification().missingFields(),
							toFilters(prepared.criteria())));
		}

		RetrievalResponse retrieval = retrievalService.retrieve(prepared.searchQuestion(), prepared.criteria());
		if (retrieval.chunks().isEmpty()) {
			return insufficient(retrieval.topK(), 0);
		}

		GroundedContext context = GroundedContext.from(retrieval.chunks(), prepared.criteria());
		AnswerDraft draft;
		GeneratedAnswer generated;
		try {
			generated = answerGenerator.generateMeasured(prepared.searchQuestion(), context);
			draft = generated.draft();
		}
		catch (InvalidAnswerDraftException exception) {
			return insufficient(retrieval.topK(), retrieval.chunks().size());
		}
		ChatMetrics metrics = new ChatMetrics(retrieval.embeddingMillis(), retrieval.searchMillis(),
				generated.millis(), generated.inputTokens(), generated.outputTokens());
		if (draft == null || draft.decision() == AnswerDecision.INSUFFICIENT_EVIDENCE) {
			return new ChatOutcome(INSUFFICIENT_ANSWER, ChatStatus.INSUFFICIENT_EVIDENCE, List.of(),
					new RetrievalSummary(retrieval.topK(), retrieval.chunks().size()), null, metrics);
		}

		CitationValidation validation = citationValidator.validateAnswered(draft, context);
		if (!validation.valid()) {
			return new ChatOutcome(INSUFFICIENT_ANSWER, ChatStatus.INSUFFICIENT_EVIDENCE, List.of(),
					new RetrievalSummary(retrieval.topK(), retrieval.chunks().size()), null, metrics);
		}

		// Phone directory answers only: copied "소속:"/"업무명:" field blocks become sentences.
		boolean citesPhoneDirectory = validation.citedSources().stream().anyMatch(source -> source.chunk().phoneDirectory());
		return new ChatOutcome(
				citesPhoneDirectory ? PhoneAnswerFormatter.format(validation.answer()) : validation.answer(),
				ChatStatus.ANSWERED,
				toAnswerSources(validation.citedSources()),
				new RetrievalSummary(retrieval.topK(), retrieval.chunks().size()), null, metrics);
	}

	/**
	 * Resolves the conditions and the text to search with. When the student answers a clarification,
	 * conditions stated in the answer fill in or replace the earlier ones and the original question is
	 * searched together with the answer. An answer that states no condition is a new question.
	 */
	public PreparedQuestion prepare(String question, QueryFilters filters, FollowUp followUp) {
		QueryCriteria stated = filterResolver.resolve(question, filters);
		QueryCriteria criteria = stated;
		String searchQuestion = question;
		String originalQuestion = question;
		if (followUp != null && statesCondition(stated)) {
			// Previously resolved conditions may deliberately contradict the original question after a correction.
			QueryCriteria previous = followUp.resolvedFilters() == null
					? filterResolver.resolve(followUp.originalQuestion(), QueryFilters.empty())
					: filterResolver.resolve("후속 질문", followUp.resolvedFilters());
			criteria = merge(previous, stated);
			searchQuestion = followUp.originalQuestion() + "\n" + question;
			originalQuestion = followUp.originalQuestion();
		}
		criteria = withReferenceDate(criteria);
		return new PreparedQuestion(
				searchQuestion,
				originalQuestion,
				criteria,
				clarificationPolicy.clarificationFor(originalQuestion, criteria).orElse(null));
	}

	private boolean statesCondition(QueryCriteria criteria) {
		return criteria.department() != null
				|| criteria.admissionYear() != null
				|| criteria.academicYear() != null;
	}

	/** The latest answer wins, so a student can also correct an earlier condition. */
	private QueryCriteria merge(QueryCriteria previous, QueryCriteria stated) {
		List<DocumentType> documentTypes = stated.documentTypes().isEmpty()
				? previous.documentTypes()
				: stated.documentTypes();
		return new QueryCriteria(
				stated.department() != null ? stated.department() : previous.department(),
				stated.admissionYear() != null ? stated.admissionYear() : previous.admissionYear(),
				stated.academicYear() != null ? stated.academicYear() : previous.academicYear(),
				documentTypes,
				null);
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

	private static QueryFilters toFilters(QueryCriteria criteria) {
		return new QueryFilters(
				criteria.department(),
				criteria.admissionYear(),
				criteria.academicYear(),
				criteria.documentTypes(),
				null);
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
