package com.hanshin.hsu_guide.chat.application;

import java.util.List;

/**
 * A request for missing conditions. {@code missingFields} uses the chat filter field names
 * ({@code department}, {@code admissionYear}) so a client can show matching inputs.
 */
public record Clarification(String message, List<String> missingFields) {

	public Clarification {
		missingFields = List.copyOf(missingFields);
	}
}
