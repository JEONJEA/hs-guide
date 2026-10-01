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
		long started = System.nanoTime();
		float[] queryEmbedding = embeddingClient.embed(question);
		long embedded = System.nanoTime();
		List<RetrievedChunk> chunks = searchStore.search(
				question,
				criteria,
				queryEmbedding,
				properties.topK(),
				properties.minScore());
		long searched = System.nanoTime();
		org.slf4j.LoggerFactory.getLogger(getClass()).info("Retrieval; traceId={}, embeddingMillis={}, searchMillis={}, chunks={}",
				org.slf4j.MDC.get("traceId"), (embedded - started) / 1_000_000, (searched - embedded) / 1_000_000, chunks.size());
		return new RetrievalResponse(criteria, properties.topK(), properties.minScore(), chunks,
				(embedded - started) / 1_000_000, (searched - embedded) / 1_000_000);
	}
}
