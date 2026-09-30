package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.RetrievedChunk;

public record GroundedSource(String sourceId, RetrievedChunk chunk) {

	public GroundedSource {
		if (sourceId == null || sourceId.isBlank() || chunk == null) {
			throw new IllegalArgumentException("Grounded source needs an id and a retrieved chunk.");
		}
	}
}
