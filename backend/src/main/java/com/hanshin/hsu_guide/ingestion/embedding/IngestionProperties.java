package com.hanshin.hsu_guide.ingestion.embedding;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "hsu.ingestion")
public record IngestionProperties(
		@Min(1) int embeddingBatchSize,
		@Min(1) int embeddingMaxAttempts,
		@NotNull Duration embeddingRetryInitialInterval,
		@DecimalMin("1.0") double embeddingRetryMultiplier,
		@NotNull Duration embeddingRetryMaxInterval) {

	public IngestionProperties {
		if (embeddingRetryInitialInterval == null
				|| embeddingRetryInitialInterval.isZero()
				|| embeddingRetryInitialInterval.isNegative()) {
			throw new IllegalArgumentException("Embedding retry initial interval must be positive.");
		}
		if (embeddingRetryMaxInterval == null
				|| embeddingRetryMaxInterval.compareTo(embeddingRetryInitialInterval) < 0) {
			throw new IllegalArgumentException("Embedding retry max interval must not be shorter than the initial interval.");
		}
	}
}
