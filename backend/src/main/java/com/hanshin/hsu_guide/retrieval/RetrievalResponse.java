package com.hanshin.hsu_guide.retrieval;

import java.util.List;

public record RetrievalResponse(
		QueryCriteria criteria,
		int topK,
		double minScore,
		List<RetrievedChunk> chunks,
		long embeddingMillis,
		long searchMillis) {
	public RetrievalResponse(QueryCriteria criteria, int topK, double minScore, List<RetrievedChunk> chunks) {
		this(criteria, topK, minScore, chunks, 0, 0);
	}

	public RetrievalResponse {
		chunks = List.copyOf(chunks);
	}
}
