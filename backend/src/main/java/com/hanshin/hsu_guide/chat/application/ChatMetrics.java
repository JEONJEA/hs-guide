package com.hanshin.hsu_guide.chat.application;

public record ChatMetrics(long embeddingMillis, long searchMillis, long generationMillis,
		Integer inputTokens, Integer outputTokens) {}
