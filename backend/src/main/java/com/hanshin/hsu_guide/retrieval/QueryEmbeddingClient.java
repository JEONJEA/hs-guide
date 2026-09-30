package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.ingestion.embedding.ChunkEmbeddingClient;
import com.hanshin.hsu_guide.ingestion.embedding.EmbeddingFailureException;

import java.util.List;

public final class QueryEmbeddingClient {

	private final ChunkEmbeddingClient embeddingClient;

	public QueryEmbeddingClient(ChunkEmbeddingClient embeddingClient) {
		this.embeddingClient = embeddingClient;
	}

	public float[] embed(String question) {
		List<float[]> result;
		try {
			result = embeddingClient.embed(List.of(question));
		}
		catch (EmbeddingFailureException exception) {
			throw new QueryEmbeddingUnavailableException(exception);
		}
		if (result.size() != 1) {
			throw new QueryEmbeddingUnavailableException();
		}
		return result.getFirst();
	}
}
