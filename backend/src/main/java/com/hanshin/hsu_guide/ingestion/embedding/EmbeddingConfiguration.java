package com.hanshin.hsu_guide.ingestion.embedding;

import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIRetryableException;
import com.openai.errors.OpenAIServiceException;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.RetryOperations;
import org.springframework.retry.support.RetryTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IngestionProperties.class)
public class EmbeddingConfiguration {

	@Bean
	ChunkEmbeddingClient chunkEmbeddingClient(
			EmbeddingModel embeddingModel,
			IngestionProperties properties,
			@Value("${hsu.embedding.dimensions}") int expectedDimensions,
			RetryOperations embeddingRetryOperations) {
		return new SpringAiChunkEmbeddingClient(
				embeddingModel,
				properties.embeddingBatchSize(),
				expectedDimensions,
				embeddingRetryOperations);
	}

	@Bean
	RetryOperations embeddingRetryOperations(IngestionProperties properties) {
		return RetryTemplate.builder()
				.maxAttempts(properties.embeddingMaxAttempts())
				.exponentialBackoff(
						properties.embeddingRetryInitialInterval(),
						properties.embeddingRetryMultiplier(),
						properties.embeddingRetryMaxInterval())
				.retryOn(EmbeddingConfiguration::isRetryable)
				.build();
	}

	private static boolean isRetryable(Throwable failure) {
		if (failure instanceof OpenAIRetryableException
				|| failure instanceof OpenAIIoException) {
			return true;
		}
		if (failure instanceof OpenAIServiceException serviceFailure) {
			int status = serviceFailure.statusCode();
			return status == 408 || status == 409 || status == 429 || status >= 500;
		}
		return false;
	}
}
