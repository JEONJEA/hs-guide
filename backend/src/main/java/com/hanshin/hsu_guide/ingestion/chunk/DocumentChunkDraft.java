package com.hanshin.hsu_guide.ingestion.chunk;

public record DocumentChunkDraft(
		String content,
		String heading,
		int pageStart,
		int pageEnd,
		int chunkIndex,
		int tokenCount,
		ChunkMetadata metadata,
		String algorithmVersion) {

	public DocumentChunkDraft {
		if (content == null || content.isBlank()) {
			throw new IllegalArgumentException("Chunk content must not be blank.");
		}
		if (pageStart < 1 || pageEnd < pageStart) {
			throw new IllegalArgumentException("Chunk page range is invalid.");
		}
		if (chunkIndex < 0) {
			throw new IllegalArgumentException("Chunk index must not be negative.");
		}
		if (tokenCount < 0) {
			throw new IllegalArgumentException("Chunk token count must not be negative.");
		}
		if (metadata == null) {
			throw new IllegalArgumentException("Chunk metadata is required.");
		}
		if (algorithmVersion == null || algorithmVersion.isBlank()) {
			throw new IllegalArgumentException("Chunking algorithm version is required.");
		}
	}
}
