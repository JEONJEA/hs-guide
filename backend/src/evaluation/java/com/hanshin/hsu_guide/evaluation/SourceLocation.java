package com.hanshin.hsu_guide.evaluation;

public record SourceLocation(String document, int pageStart, int pageEnd, String heading, String content) {
	public SourceLocation(String document, int pageStart, int pageEnd) {
		this(document, pageStart, pageEnd, null, null);
	}
}
