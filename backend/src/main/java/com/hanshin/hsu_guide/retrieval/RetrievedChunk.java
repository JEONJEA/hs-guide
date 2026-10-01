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
		double score,
		String documentType) {

	public RetrievedChunk(long chunkId, long documentId, String content, String heading, int pageStart, int pageEnd,
			String documentTitle, String sourceUrl, double distance, double score) {
		this(chunkId, documentId, content, heading, pageStart, pageEnd, documentTitle, sourceUrl, distance, score, null);
	}

	public boolean phoneDirectory() {
		return "PHONE_DIRECTORY".equals(documentType);
	}
}
