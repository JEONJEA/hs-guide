package com.hanshin.hsu_guide.retrieval;

import java.util.List;

public final class RetrievalService {

	private final QueryFilterResolver filterResolver;
	private final QueryEmbeddingClient embeddingClient;
	private final VectorSearchStore searchStore;
	private final RetrievalProperties properties;

	public RetrievalService(
			QueryFilterResolver filterResolver,
			QueryEmbeddingClient embeddingClient,
			VectorSearchStore searchStore,
			RetrievalProperties properties) {
		this.filterResolver = filterResolver;
		this.embeddingClient = embeddingClient;
		this.searchStore = searchStore;
		this.properties = properties;
	}

	public RetrievalResponse retrieve(String question, QueryFilters explicitFilters) {
		QueryCriteria criteria = filterResolver.resolve(question, explicitFilters);
		return retrieve(question, criteria);
	}

	public RetrievalResponse retrieve(String question, QueryCriteria criteria) {
		float[] queryEmbedding = embeddingClient.embed(question);
		List<RetrievedChunk> chunks = searchStore.search(
				criteria,
				queryEmbedding,
				properties.topK(),
				properties.minScore());
		return new RetrievalResponse(criteria, properties.topK(), properties.minScore(), chunks);
	}
}
