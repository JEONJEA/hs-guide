package com.hanshin.hsu_guide.ingestion.chunk;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "hsu.chunking")
public record ChunkingProperties(
		@Min(1) int maxTokens,
		@Min(0) int overlapTokens,
		@NotBlank String algorithmVersion) {

	public ChunkingProperties {
		if (maxTokens < 1) {
			throw new IllegalArgumentException("maxTokens must be positive.");
		}
		if (overlapTokens < 0 || overlapTokens >= maxTokens) {
			throw new IllegalArgumentException("overlapTokens must be between 0 and maxTokens - 1.");
		}
		if (algorithmVersion == null || algorithmVersion.isBlank()) {
			throw new IllegalArgumentException("algorithmVersion must not be blank.");
		}
	}
}
