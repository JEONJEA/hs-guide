package com.hanshin.hsu_guide.ingestion.embedding;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.retry.RetryOperations;

import java.util.ArrayList;
import java.util.List;

public class SpringAiChunkEmbeddingClient implements ChunkEmbeddingClient {

	private final EmbeddingModel embeddingModel;
	private final int batchSize;
	private final int expectedDimensions;
	private final RetryOperations retryOperations;

	public SpringAiChunkEmbeddingClient(
			EmbeddingModel embeddingModel,
			int batchSize,
			int expectedDimensions,
			RetryOperations retryOperations) {
		if (batchSize < 1 || expectedDimensions < 1) {
			throw new IllegalArgumentException("Embedding batch size and dimensions must be positive.");
		}
		this.embeddingModel = embeddingModel;
		this.batchSize = batchSize;
		this.expectedDimensions = expectedDimensions;
		this.retryOperations = retryOperations;
	}

	@Override
	public List<float[]> embed(List<String> contents) {
		if (contents.isEmpty()) {
			return List.of();
		}

		List<float[]> embeddings = new ArrayList<>(contents.size());
		for (int start = 0; start < contents.size(); start += batchSize) {
			int end = Math.min(start + batchSize, contents.size());
			List<String> batchContents = contents.subList(start, end);
			List<float[]> batch;
			try {
				batch = retryOperations.execute(context ->
						embeddingModel.embed(batchContents));
			}
			catch (RuntimeException exception) {
				throw new EmbeddingFailureException(exception);
			}
			validateBatch(batch, end - start);
			embeddings.addAll(batch);
		}
		return List.copyOf(embeddings);
	}

	private void validateBatch(List<float[]> batch, int expectedSize) {
		if (batch == null || batch.size() != expectedSize) {
			throw new EmbeddingFailureException();
		}
		for (float[] vector : batch) {
			if (vector == null || vector.length != expectedDimensions) {
				throw new EmbeddingFailureException();
			}
			for (float value : vector) {
				if (!Float.isFinite(value)) {
					throw new EmbeddingFailureException();
				}
			}
		}
	}
}
