package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class ReviewedGuideScopeTest {
	@Test
	void widensOnlyReviewedCommonSectionsAndPreservesCohortRestrictions() {
		var metadata = new ChunkMetadata(DocumentType.STUDENT_LIFE_GUIDE, "대학생활", null, 2026,
				null, null, null, null, null, ReviewedGuideScope.SOURCE);
		var result = ReviewedGuideScope.apply(List.of(
				chunk(16, "2026학번 신입생 입학", metadata),
				chunk(17, "2025학년도 신입생부터 다전공 이수 필수", metadata),
				chunk(38, "부전공 21학점", metadata),
				chunk(40, "일반휴학 6학기", metadata)), metadata);
		assertThat(result.get(0).metadata().admissionYearFrom()).isEqualTo(2026);
		assertThat(result.get(0).metadata().admissionYearTo()).isEqualTo(2026);
		assertThat(result.get(1).metadata().admissionYearFrom()).isEqualTo(2025);
		assertThat(result.get(1).metadata().admissionYearTo()).isNull();
		assertThat(result.get(2).metadata().admissionYearFrom()).isNull();
		assertThat(result.get(3).metadata().admissionYearTo()).isNull();
	}
	private DocumentChunkDraft chunk(int page, String text, ChunkMetadata metadata) {
		return new DocumentChunkDraft(text, null, page, page, page, 10, metadata, "heading-paragraph-v3");
	}
}
