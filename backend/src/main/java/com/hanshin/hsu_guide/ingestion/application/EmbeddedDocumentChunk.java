package com.hanshin.hsu_guide.ingestion.application;

import com.hanshin.hsu_guide.ingestion.chunk.DocumentChunkDraft;

public record EmbeddedDocumentChunk(DocumentChunkDraft draft, float[] embedding) {

	public EmbeddedDocumentChunk {
		if (draft == null || embedding == null) {
			throw new IllegalArgumentException("Chunk draft and embedding are required.");
		}
		embedding = embedding.clone();
	}

	@Override
	public float[] embedding() {
		return embedding.clone();
	}
}
