package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.DepartmentDictionary;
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
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChatServiceTest {

	@Test
	void deduplicatesCitedChunksFromTheSameDocumentAndPageRange() {
		RetrievalProperties properties = new RetrievalProperties(5, 0.0, List.of("컴퓨터공학부"), List.of());
		QueryFilterResolver resolver = new QueryFilterResolver(new DepartmentDictionary(properties.departments()));
		List<RetrievedChunk> chunks = List.of(
				chunk(1, "첫 번째 조각"),
				chunk(2, "두 번째 조각"));
		VectorSearchStore store = (criteria, embedding, topK, minScore) -> chunks;
		RetrievalService retrievalService = new RetrievalService(
				resolver,
				new QueryEmbeddingClient(contents -> List.of(new float[]{1.0f})),
				store,
				properties);
		GroundedAnswerGenerator generator = (question, context) -> new AnswerDraft(
				AnswerDecision.ANSWERED,
				"두 조각을 사용한 답변",
				List.of("S1", "S2"));
		ChatService service = new ChatService(
				resolver,
				new ClarificationPolicy(),
				retrievalService,
				generator,
				new CitationValidator(),
				properties,
				Clock.fixed(Instant.parse("2026-09-30T00:00:00Z"), ZoneId.of("Asia/Seoul")));

		ChatOutcome outcome = service.answer("휴학 질문", QueryFilters.empty());

		assertThat(outcome.status()).isEqualTo(ChatStatus.ANSWERED);
		assertThat(outcome.sources()).containsExactly(new AnswerSource(
				"휴학 안내",
				2,
				2,
				"https://www.hs.ac.kr/leave"));
		assertThat(outcome.retrieval().returnedChunkCount()).isEqualTo(2);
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
