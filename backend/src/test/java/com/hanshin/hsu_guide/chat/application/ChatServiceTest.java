package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.retrieval.DepartmentDictionary;
import com.hanshin.hsu_guide.retrieval.QueryCriteria;
import com.hanshin.hsu_guide.retrieval.QueryEmbeddingClient;
import com.hanshin.hsu_guide.retrieval.QueryFilterResolver;
import com.hanshin.hsu_guide.retrieval.QueryFilters;
import com.hanshin.hsu_guide.retrieval.RetrievalProperties;
import com.hanshin.hsu_guide.retrieval.RetrievalService;
import com.hanshin.hsu_guide.retrieval.RetrievedChunk;
import com.hanshin.hsu_guide.retrieval.VectorSearchStore;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ChatServiceTest {

	@Test
	void recoversOriginalConditionsWhenLegacyFollowUpOmitsResolvedFilters() {
		var prepared = service(List.of()).prepare("21학번", QueryFilters.empty(),
				new FollowUp("컴공 졸업학점 알려줘", null));
		assertThat(prepared.criteria().department()).isEqualTo("컴퓨터공학부");
		assertThat(prepared.criteria().admissionYear()).isEqualTo(2021);
		assertThat(prepared.needsClarification()).isFalse();
	}

	private final List<String> embeddedQuestions = new ArrayList<>();
	private final List<QueryCriteria> searchedCriteria = new ArrayList<>();
	private final List<String> generatedQuestions = new ArrayList<>();
	private final List<QueryCriteria> generatedCriteria = new ArrayList<>();
	private String modelAnswer = "조각을 사용한 답변";

	@Test
	void rewritesCopiedFieldLinesOnlyWhenAPhoneDirectoryRowIsCited() {
		modelAnswer = "소속: 인권센터\n업무명: 인권센터_담당\n전화번호: 031-379-0807 | 실번호: 6125";
		RetrievedChunk row = new RetrievedChunk(3, 50, "소속: 인권센터", "인권센터 > 인권센터_담당", 2, 2,
				"교내 전화번호", "https://www.hs.ac.kr/kor/4986/subview.do", 0.1, 0.9, "PHONE_DIRECTORY");

		ChatOutcome phone = service(List.of(row)).answer("인권센터 전화번호 알려줘", QueryFilters.empty());
		ChatOutcome other = service(List.of(chunk(1, "휴학 안내"))).answer("휴학 질문", QueryFilters.empty());

		assertThat(phone.answer()).isEqualTo("인권센터 인권센터_담당 전화번호는 031-379-0807이고, 실번호는 6125입니다.");
		assertThat(other.answer()).isEqualTo(modelAnswer);
	}

	@Test
	void keepsCorrectionsAcrossThreeTurnsAndSendsResolvedConditionsToModel() {
		ChatService service = service(List.of(chunk(1, "사회복지학 48")));
		ChatOutcome first = service.answer("컴공 졸업요건 알려줘", QueryFilters.empty());
		ChatOutcome corrected = service.answer("아니 사복이요", QueryFilters.empty(), followUpOf(first));
		assertThat(corrected.clarification().resolvedFilters().department()).isEqualTo("사회복지학");
		ChatOutcome result = service.answer("23학번", QueryFilters.empty(), followUpOf(corrected));
		assertThat(result.status()).isEqualTo(ChatStatus.ANSWERED);
		assertThat(generatedCriteria).singleElement().satisfies(criteria -> {
			assertThat(criteria.department()).isEqualTo("사회복지학");
			assertThat(criteria.admissionYear()).isEqualTo(2023);
		});
	}

	@Test
	void sendsIntermediateAdmissionYearAndExplicitFiltersToModel() {
		ChatService service = service(List.of(chunk(1, "학과별 학점 표")));
		ChatOutcome first = service.answer("졸업학점 알려줘", QueryFilters.empty());
		ChatOutcome second = service.answer("21학번", QueryFilters.empty(), followUpOf(first));
		service.answer("사복이요", QueryFilters.empty(), followUpOf(second));
		assertThat(generatedCriteria.getFirst().admissionYear()).isEqualTo(2021);
		service.answer("졸업요건 알려줘", new QueryFilters("컴퓨터공학부", 2021, null, List.of(), null));
		assertThat(generatedCriteria.getLast().department()).isEqualTo("컴퓨터공학부");
		assertThat(generatedCriteria.getLast().admissionYear()).isEqualTo(2021);
	}

	@Test
	void deduplicatesCitedChunksFromTheSameDocumentAndPageRange() {
		ChatService service = service(List.of(chunk(1, "첫 번째 조각"), chunk(2, "두 번째 조각")));

		ChatOutcome outcome = service.answer("휴학 질문", QueryFilters.empty());

		assertThat(outcome.status()).isEqualTo(ChatStatus.ANSWERED);
		assertThat(outcome.sources()).containsExactly(new AnswerSource(
				"휴학 안내",
				2,
				2,
				"https://www.hs.ac.kr/leave"));
		assertThat(outcome.retrieval().returnedChunkCount()).isEqualTo(2);
		assertThat(outcome.clarification()).isNull();
	}

	@Test
	void returnsClarificationStateThatAnswerCanContinue() {
		ChatService service = service(List.of(chunk(1, "2021학번 컴퓨터공학부 72 36 130")));

		ChatOutcome first = service.answer("컴퓨터공학부 졸업요건 알려줘", QueryFilters.empty());

		assertThat(first.status()).isEqualTo(ChatStatus.NEEDS_CLARIFICATION);
		assertThat(first.clarification().originalQuestion()).isEqualTo("컴퓨터공학부 졸업요건 알려줘");
		assertThat(first.clarification().missingFields()).containsExactly("admissionYear");
		assertThat(first.clarification().resolvedFilters()).isEqualTo(new QueryFilters(
				"컴퓨터공학부", null, null, List.of(), null));
		assertThat(embeddedQuestions).isEmpty();

		ChatOutcome second = service.answer("21학번이요", QueryFilters.empty(), followUpOf(first));

		assertThat(second.status()).isEqualTo(ChatStatus.ANSWERED);
		assertThat(second.clarification()).isNull();
		assertThat(searchedCriteria).singleElement().satisfies(criteria -> {
			assertThat(criteria.department()).isEqualTo("컴퓨터공학부");
			assertThat(criteria.admissionYear()).isEqualTo(2021);
			assertThat(criteria.documentTypes()).isEmpty();
			assertThat(criteria.referenceDate()).isEqualTo(LocalDate.of(2026, 9, 30));
		});
		assertThat(embeddedQuestions).containsExactly("컴퓨터공학부 졸업요건 알려줘\n21학번이요");
		assertThat(generatedQuestions).containsExactly("컴퓨터공학부 졸업요건 알려줘\n21학번이요");
	}

	@Test
	void keepsOriginalQuestionWhileConditionsAreStillMissing() {
		ChatService service = service(List.of());

		ChatOutcome first = service.answer("졸업학점이 몇 학점이야?", QueryFilters.empty());
		ChatOutcome second = service.answer("21학번", QueryFilters.empty(), followUpOf(first));

		assertThat(second.status()).isEqualTo(ChatStatus.NEEDS_CLARIFICATION);
		assertThat(second.answer()).isEqualTo("정확한 졸업요건을 확인하려면 학과를 알려주세요.");
		assertThat(second.clarification().originalQuestion()).isEqualTo("졸업학점이 몇 학점이야?");
		assertThat(second.clarification().missingFields()).containsExactly("department");
		assertThat(second.clarification().resolvedFilters().admissionYear()).isEqualTo(2021);

		ChatOutcome third = service.answer("사복이요", QueryFilters.empty(), followUpOf(second));

		assertThat(third.status()).isEqualTo(ChatStatus.INSUFFICIENT_EVIDENCE);
		assertThat(searchedCriteria).singleElement().satisfies(criteria -> {
			assertThat(criteria.department()).isEqualTo("사회복지학");
			assertThat(criteria.admissionYear()).isEqualTo(2021);
		});
		assertThat(embeddedQuestions).containsExactly("졸업학점이 몇 학점이야?\n사복이요");
	}

	@Test
	void latestAnswerCorrectsAnEarlierCondition() {
		ChatService service = service(List.of(chunk(1, "사회복지학 48")));

		PreparedQuestion prepared = service.prepare(
				"아 죄송해요, 사복이에요 23학번",
				QueryFilters.empty(),
				new FollowUp("컴퓨터공학부 졸업요건 알려줘", new QueryFilters(
						"컴퓨터공학부", null, null, List.of(), null)));

		assertThat(prepared.needsClarification()).isFalse();
		assertThat(prepared.criteria().department()).isEqualTo("사회복지학");
		assertThat(prepared.criteria().admissionYear()).isEqualTo(2023);
	}

	@Test
	void treatsAnswerWithoutAnyConditionAsNewQuestion() {
		ChatService service = service(List.of(chunk(1, "휴학은 통산 6학기")));

		ChatOutcome first = service.answer("졸업요건 알려줘", QueryFilters.empty());
		ChatOutcome second = service.answer("그냥 휴학은 최대 몇 학기까지 돼?", QueryFilters.empty(), followUpOf(first));

		assertThat(second.status()).isEqualTo(ChatStatus.ANSWERED);
		assertThat(searchedCriteria).singleElement()
				.satisfies(criteria -> assertThat(criteria.documentTypes()).isEmpty());
		assertThat(embeddedQuestions).containsExactly("그냥 휴학은 최대 몇 학기까지 돼?");
	}

	private FollowUp followUpOf(ChatOutcome outcome) {
		return new FollowUp(outcome.clarification().originalQuestion(), outcome.clarification().resolvedFilters());
	}

	private ChatService service(List<RetrievedChunk> chunks) {
		RetrievalProperties properties = new RetrievalProperties(
				5, 0.0, List.of("컴퓨터공학부", "사회복지학"), List.of());
		QueryFilterResolver resolver = new QueryFilterResolver(new DepartmentDictionary(
				properties.departments(),
				Map.of("컴퓨터공학부", List.of("컴공"), "사회복지학", List.of("사복"))));
		VectorSearchStore store = (criteria, embedding, topK, minScore) -> {
			searchedCriteria.add(criteria);
			return chunks;
		};
		RetrievalService retrievalService = new RetrievalService(
				resolver,
				new QueryEmbeddingClient(contents -> {
					embeddedQuestions.add(contents.getFirst());
					return List.of(new float[]{1.0f});
				}),
				store,
				properties);
		GroundedAnswerGenerator generator = (question, context) -> {
			generatedCriteria.add(context.criteria());
			generatedQuestions.add(question);
			return new AnswerDraft(
					AnswerDecision.ANSWERED,
					modelAnswer,
					context.sources().stream().map(GroundedSource::sourceId).toList());
		};
		return new ChatService(
				resolver,
				new ClarificationPolicy(),
				retrievalService,
				generator,
				new CitationValidator(),
				properties,
				Clock.fixed(Instant.parse("2026-09-30T00:00:00Z"), ZoneId.of("Asia/Seoul")));
	}

	private RetrievedChunk chunk(long chunkId, String content) {
		return new RetrievedChunk(
				chunkId,
				10,
				content,
				"휴학",
				2,
				2,
				"휴학 안내",
				"https://www.hs.ac.kr/leave",
				0.1,
				0.9);
	}
}
