package com.hanshin.hsu_guide.ingestion.chunk;

import com.knuddels.jtokkit.api.EncodingType;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;

public final class JTokkitChunkTokenCounter implements ChunkTokenCounter {

	private final JTokkitTokenCountEstimator estimator =
			new JTokkitTokenCountEstimator(EncodingType.CL100K_BASE);

	@Override
	public int count(String text) {
		if (text == null) {
			throw new IllegalArgumentException("Text is required for token counting.");
		}
		return estimator.estimate(text);
	}
}
