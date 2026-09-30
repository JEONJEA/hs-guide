package com.hanshin.hsu_guide.ingestion.embedding;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.embedding.EmbeddingModel;
import com.openai.errors.OpenAIRetryableException;
import org.springframework.retry.RetryOperations;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpringAiChunkEmbeddingClientTest {

	@Test
	void embeds_contents_in_configured_batches_and_preserves_order() {
		RecordingEmbeddingModel embeddingModel = new RecordingEmbeddingModel(
				List.of(vector(0), vector(1)),
				List.of(vector(2), vector(3)),
				List.of(vector(4)));
		ChunkEmbeddingClient client = client(embeddingModel);

		List<float[]> result = client.embed(List.of("zero", "one", "two", "three", "four"));

		assertThat(result).hasSize(5);
		assertThat(result).extracting(vector -> vector[0])
				.containsExactly(0.0f, 1.0f, 2.0f, 3.0f, 4.0f);
		assertThat(embeddingModel.calls()).containsExactly(
				List.of("zero", "one"),
				List.of("two", "three"),
				List.of("four"));
	}

	@Test
	void returns_empty_without_calling_model() {
		RecordingEmbeddingModel embeddingModel = new RecordingEmbeddingModel();
		ChunkEmbeddingClient client = client(embeddingModel);

		List<float[]> result = client.embed(List.of());

		assertThat(result).isEmpty();
		assertThat(embeddingModel.calls()).isEmpty();
	}

	@Test
	void rejects_result_count_mismatch() {
		ChunkEmbeddingClient client = client(new RecordingEmbeddingModel(List.of(vector(0))));

		assertThatThrownBy(() -> client.embed(List.of("zero", "one")))
				.isInstanceOf(EmbeddingFailureException.class)
				.hasMessage("문서 embedding을 생성할 수 없습니다.");
	}

	@Test
	void rejects_invalid_vectors_before_persistence() {
		float[] wrongDimensions = new float[1535];
		float[] notANumber = vector(1);
		notANumber[2] = Float.NaN;
		float[] infinite = vector(2);
		infinite[2] = Float.POSITIVE_INFINITY;

		assertInvalidResponse(Collections.singletonList(null));
		assertInvalidResponse(List.of(wrongDimensions));
		assertInvalidResponse(List.of(notANumber));
		assertInvalidResponse(List.of(infinite));
	}

	@Test
	void wraps_provider_failure_without_exposing_provider_message() {
		RecordingEmbeddingModel embeddingModel = new RecordingEmbeddingModel(
				new IllegalStateException("provider-secret-response"));
		ChunkEmbeddingClient client = client(embeddingModel);

		assertThatThrownBy(() -> client.embed(List.of("content")))
				.isInstanceOf(EmbeddingFailureException.class)
				.hasMessage("문서 embedding을 생성할 수 없습니다.")
				.message()
				.doesNotContain("provider-secret-response");
	}

	private void assertInvalidResponse(List<float[]> response) {
		ChunkEmbeddingClient client = client(new RecordingEmbeddingModel(response));
		assertThatThrownBy(() -> client.embed(List.of("content")))
				.isInstanceOf(EmbeddingFailureException.class);
	}

	@Test
	void retries_transient_provider_failure_at_most_three_attempts() {
		FlakyEmbeddingModel embeddingModel = new FlakyEmbeddingModel(
				new OpenAIRetryableException("temporary"),
				2,
				List.of(vector(7)));

		List<float[]> result = client(embeddingModel).embed(List.of("content"));

		assertThat(embeddingModel.callCount()).isEqualTo(3);
		assertThat(result.getFirst()[0]).isEqualTo(7.0f);
	}

	@Test
	void does_not_retry_non_transient_provider_failure() {
		FlakyEmbeddingModel embeddingModel = new FlakyEmbeddingModel(
				new IllegalArgumentException("bad request"),
				3,
				List.of(vector(7)));

		assertThatThrownBy(() -> client(embeddingModel).embed(List.of("content")))
				.isInstanceOf(EmbeddingFailureException.class);
		assertThat(embeddingModel.callCount()).isEqualTo(1);
	}

	private ChunkEmbeddingClient client(EmbeddingModel embeddingModel) {
		IngestionProperties properties = new IngestionProperties(
				2,
				3,
				Duration.ofMillis(1),
				2.0,
				Duration.ofMillis(4));
		RetryOperations retryOperations = new EmbeddingConfiguration()
				.embeddingRetryOperations(properties);
		return new SpringAiChunkEmbeddingClient(embeddingModel, 2, 1536, retryOperations);
	}

	private float[] vector(float marker) {
		float[] vector = new float[1536];
		vector[0] = marker;
		return vector;
	}

	private static final class RecordingEmbeddingModel implements EmbeddingModel {

		private final Deque<List<float[]>> responses = new ArrayDeque<>();
		private final List<List<String>> calls = new ArrayList<>();
		private final RuntimeException failure;

		@SafeVarargs
		private RecordingEmbeddingModel(List<float[]>... responses) {
			this.responses.addAll(List.of(responses));
			this.failure = null;
		}

		private RecordingEmbeddingModel(RuntimeException failure) {
			this.failure = failure;
		}

		@Override
		public List<float[]> embed(List<String> contents) {
			calls.add(List.copyOf(contents));
			if (failure != null) {
				throw failure;
			}
			return responses.removeFirst();
		}

		private List<List<String>> calls() {
			return List.copyOf(calls);
		}

		@Override
		public EmbeddingResponse call(EmbeddingRequest request) {
			throw new UnsupportedOperationException();
		}

		@Override
		public float[] embed(Document document) {
			throw new UnsupportedOperationException();
		}
	}

	private static final class FlakyEmbeddingModel implements EmbeddingModel {

		private final RuntimeException failure;
		private final int failureCount;
		private final List<float[]> response;
		private int calls;

		private FlakyEmbeddingModel(
				RuntimeException failure,
				int failureCount,
				List<float[]> response) {
			this.failure = failure;
			this.failureCount = failureCount;
			this.response = response;
		}

		@Override
		public List<float[]> embed(List<String> contents) {
			calls++;
			if (calls <= failureCount) {
				throw failure;
			}
			return response;
		}

		private int callCount() {
			return calls;
		}

		@Override
		public EmbeddingResponse call(EmbeddingRequest request) {
			throw new UnsupportedOperationException();
		}

		@Override
		public float[] embed(Document document) {
			throw new UnsupportedOperationException();
		}
	}
}
