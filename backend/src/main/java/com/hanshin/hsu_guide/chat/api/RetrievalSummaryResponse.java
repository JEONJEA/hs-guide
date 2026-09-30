package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.chat.application.RetrievalSummary;

public record RetrievalSummaryResponse(int topK, int returnedChunkCount) {

	static RetrievalSummaryResponse from(RetrievalSummary summary) {
		return new RetrievalSummaryResponse(summary.topK(), summary.returnedChunkCount());
	}
}
