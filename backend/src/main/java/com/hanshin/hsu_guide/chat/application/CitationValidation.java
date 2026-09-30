package com.hanshin.hsu_guide.chat.application;

import java.util.List;

public record CitationValidation(
		boolean valid,
		String answer,
		List<GroundedSource> citedSources) {

	public CitationValidation {
		citedSources = citedSources == null ? List.of() : List.copyOf(citedSources);
	}

	public static CitationValidation invalid() {
		return new CitationValidation(false, null, List.of());
	}
}
