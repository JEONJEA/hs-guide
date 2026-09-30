package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.chat.application.AnswerSource;

public record ChatSourceResponse(
		String document,
		int pageStart,
		int pageEnd,
		String sourceUrl) {

	static ChatSourceResponse from(AnswerSource source) {
		return new ChatSourceResponse(
				source.document(),
				source.pageStart(),
				source.pageEnd(),
				source.sourceUrl());
	}
}
