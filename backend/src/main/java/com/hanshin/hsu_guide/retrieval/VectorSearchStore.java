package com.hanshin.hsu_guide.retrieval;

import java.util.List;

public interface VectorSearchStore {

	default List<RetrievedChunk> search(String question, QueryCriteria criteria,
			float[] queryEmbedding, int topK, double minScore) {
		return search(criteria, queryEmbedding, topK, minScore);
	}

	List<RetrievedChunk> search(
			QueryCriteria criteria,
			float[] queryEmbedding,
			int topK,
			double minScore);
}
