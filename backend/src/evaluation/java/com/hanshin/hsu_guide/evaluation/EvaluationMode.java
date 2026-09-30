package com.hanshin.hsu_guide.evaluation;

import java.util.Locale;

public enum EvaluationMode {
	/** Resolver, query embedding and vector search only. No chat model call. */
	RETRIEVAL,
	/** Retrieval metrics plus the full chat flow, including the chat model. */
	FULL;

	public static EvaluationMode parse(String value) {
		return valueOf(value.trim().toUpperCase(Locale.ROOT));
	}
}
