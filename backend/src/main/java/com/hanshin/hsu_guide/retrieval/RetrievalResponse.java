package com.hanshin.hsu_guide.retrieval;

import java.util.List;

public record RetrievalResponse(
		QueryCriteria criteria,
		int topK,
		double minScore,
		List<RetrievedChunk> chunks) {

	public RetrievalResponse {
		chunks = List.copyOf(chunks);
	}
}
