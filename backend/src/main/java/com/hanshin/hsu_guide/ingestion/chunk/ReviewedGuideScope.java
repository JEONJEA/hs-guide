package com.hanshin.hsu_guide.ingestion.chunk;

import java.util.List;

/** Source-specific review, not a heuristic for arbitrary PDFs. See docs/GUIDE_SCOPE_REVIEW.md. */
final class ReviewedGuideScope {
	static final String SOURCE = "https://www.hs.ac.kr/bbs/kor/24/153131/artclView.do";

	static List<DocumentChunkDraft> apply(List<DocumentChunkDraft> chunks, ChunkMetadata document) {
		if (!SOURCE.equals(document.sourceUrl()) || !Integer.valueOf(2026).equals(document.academicYear())) {
			return chunks;
		}
		return chunks.stream().map(chunk -> {
			Integer from = 2026;
			Integer to = 2026;
			// Only reviewed common sections are widened; the rest remain conservative.
			String heading = chunk.heading() == null ? "" : chunk.heading();
			boolean common = chunk.pageStart() >= 38 && chunk.pageEnd() <= 41
					|| chunk.pageStart() == 37 && chunk.pageEnd() == 37
					&& (heading.startsWith("2. 성적 평가") || heading.startsWith("1) 성적평가")
					|| heading.startsWith("2) 예외 적용") || heading.startsWith("3. 복수전공"));
			if (common) {
				from = null;
				to = null;
			} else if (chunk.pageStart() >= 16 && chunk.pageEnd() <= 17
					&& chunk.content().contains("2025학년도 신입생부터")
					&& !chunk.content().contains("2026학번 신입생 입학")) {
				from = 2025;
				to = null;
			}
			return new DocumentChunkDraft(chunk.content(), chunk.heading(), chunk.pageStart(), chunk.pageEnd(),
					chunk.chunkIndex(), chunk.tokenCount(), chunk.metadata().withAdmissionYears(from, to), chunk.algorithmVersion());
		}).toList();
	}
}
