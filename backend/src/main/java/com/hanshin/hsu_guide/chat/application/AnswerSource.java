package com.hanshin.hsu_guide.chat.application;

public record AnswerSource(
		String document,
		int pageStart,
		int pageEnd,
		String sourceUrl) {
}
