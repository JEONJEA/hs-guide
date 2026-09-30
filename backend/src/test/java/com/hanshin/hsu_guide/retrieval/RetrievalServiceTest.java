package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.ingestion.embedding.ChunkEmbeddingClient;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RetrievalServiceTest {

	@Test
	void embedsQuestionThenSearchesWithResolvedCriteriaAndConfiguredLimits() {
		List<List<String>> embeddingCalls = new ArrayList<>();
		ChunkEmbeddingClient embeddings = contents -> {
			embeddingCalls.add(contents);
			return List.of(new float[]{1.0f, 0.0f});
		};
		CapturingSearchStore searchStore = new CapturingSearchStore();
		RetrievalProperties properties = new RetrievalProperties(5, 0.35, List.of("컴퓨터공학부"), List.of());
		QueryFilterResolver resolver = new QueryFilterResolver(new DepartmentDictionary(properties.departments()));
		RetrievalService service = new RetrievalService(
				resolver,
				new QueryEmbeddingClient(embeddings),
				searchStore,
				properties);

		RetrievalResponse response = service.retrieve("2023학번 컴퓨터공학부 졸업요건", QueryFilters.empty());

		assertThat(embeddingCalls).containsExactly(List.of("2023학번 컴퓨터공학부 졸업요건"));
		assertThat(searchStore.criteria.department()).isEqualTo("컴퓨터공학부");
		assertThat(searchStore.criteria.admissionYear()).isEqualTo(2023);
		assertThat(searchStore.embedding).containsExactly(1.0f, 0.0f);
		assertThat(searchStore.topK).isEqualTo(5);
		assertThat(searchStore.minScore).isEqualTo(0.35);
		assertThat(response.chunks()).hasSize(1);
		assertThat(response.chunks().getFirst().documentTitle()).isEqualTo("검색 문서");
	}

	private static final class CapturingSearchStore implements VectorSearchStore {
		private QueryCriteria criteria;
		private float[] embedding;
		private int topK;
		private double minScore;

		@Override
		public List<RetrievedChunk> search(
				QueryCriteria criteria,
				float[] queryEmbedding,
				int topK,
				double minScore) {
			this.criteria = criteria;
			this.embedding = queryEmbedding;
			this.topK = topK;
			this.minScore = minScore;
			return List.of(new RetrievedChunk(
					1,
					2,
					"검색 본문",
					"제목",
					3,
					4,
					"검색 문서",
					"https://www.hs.ac.kr/document",
					0.1,
					0.9));
		}
	}
}
