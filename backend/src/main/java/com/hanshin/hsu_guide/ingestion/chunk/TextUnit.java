package com.hanshin.hsu_guide.ingestion.chunk;

record TextUnit(
		String text,
		String heading,
		int pageStart,
		int pageEnd,
		boolean headingBoundary) {

	TextUnit {
		if (text == null || text.isBlank()) {
			throw new IllegalArgumentException("Text unit must not be blank.");
		}
		if (pageStart < 1 || pageEnd < pageStart) {
			throw new IllegalArgumentException("Text unit page range is invalid.");
		}
	}
}
