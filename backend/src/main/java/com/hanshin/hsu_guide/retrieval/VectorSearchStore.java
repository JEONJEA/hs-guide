package com.hanshin.hsu_guide.retrieval;

import java.util.List;

public interface VectorSearchStore {

	List<RetrievedChunk> search(
			QueryCriteria criteria,
			float[] queryEmbedding,
			int topK,
			double minScore);
}
