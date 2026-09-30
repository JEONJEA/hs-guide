package com.hanshin.hsu_guide.retrieval;

public record RetrievedChunk(
		long chunkId,
		long documentId,
		String content,
		String heading,
		int pageStart,
		int pageEnd,
		String documentTitle,
		String sourceUrl,
		double distance,
		double score) {
}
