package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AcademicCalendarChunkerTest {
	private final ChunkMetadata metadata = new ChunkMetadata(DocumentType.ACADEMIC_GUIDE, "학사", null,
			null, null, null, null, null, null, "https://www.hs.ac.kr/kor/4837/subview.do");
	private final ChunkTokenCounter counter = new JTokkitChunkTokenCounter();
	private final DocumentChunker chunker = new ChunkingConfiguration().documentChunker(counter,
			new ChunkingProperties(500, 50, "test-v1"));

	@Test
	void keeps_grade_dates_with_their_event_instead_of_the_following_leave_dates() {
		var chunks = chunker.chunk(List.of(new ExtractedPage(1, """
				학사일정
				◀ 2026 년 ▶
				3월
				03-01 (일)
				1학기 개강일
				6월
				06-16 (화) ~ 06-25 (목)
				성적입력기간
				06-26 (금) ~ 06-29 (월)
				성적조회·이의신청 및 정정기간
				7월
				07-07 (화) ~ 07-09 (목)
				복학,휴학기간
				9월
				09-01 (화)
				2학기 개강일, 수업시작일
				12월
				12-24 (목) ~ 12-28 (월)
				성적조회·이의신청 및 정정기간
				개인정보처리방침 이메일무단수집거부
				Copyright 2017 University
				""")), metadata);

		assertThat(chunks).hasSize(6).allSatisfy(chunk -> {
			assertThat(chunk.algorithmVersion()).isEqualTo(AcademicCalendarChunker.ALGORITHM_VERSION);
			assertThat(chunk.metadata().academicYear()).isEqualTo(2026);
			assertThat(chunk.tokenCount()).isLessThanOrEqualTo(500);
			assertThat(chunk.content()).doesNotContain("Copyright", "개인정보처리방침");
		});
		assertThat(chunks.get(2).content()).contains("1학기", "성적조회", "기간: 2026-06-26 ~ 2026-06-29")
				.doesNotContain("2026-07-07", "성적입력");
		assertThat(chunks.get(5).content()).contains("2학기", "기간: 2026-12-24 ~ 2026-12-28")
				.doesNotContain("1학기");
	}

	@Test
	void joins_an_event_wrapped_across_pages_and_preserves_its_actual_citation_pages() {
		var chunks = chunker.chunk(List.of(
				new ExtractedPage(1, "학사일정\n2027 년\n06-25 (금) ~ 06-28 (월)"),
				new ExtractedPage(2, "성적조회·이의신청 및 정정기간\n07-06 (화) ~ 07-08 (목)\n복학,휴학기간")), metadata);

		assertThat(chunks).hasSize(2);
		assertThat(chunks.getFirst().content()).contains("2027-06-25 ~ 2027-06-28", "성적조회");
		assertThat(chunks.getFirst().pageStart()).isEqualTo(1);
		assertThat(chunks.getFirst().pageEnd()).isEqualTo(2);
		assertThat(chunks.getLast().pageStart()).isEqualTo(2);
	}

	@Test
	void carries_a_winter_date_range_into_the_following_calendar_year() {
		var chunks = chunker.chunk(List.of(new ExtractedPage(1,
				"학사일정\n2027 년\n12-14 (화) ~ 01-05 (수)\n겨울계절학기\n12-24 (금)\n성탄절")), metadata);

		assertThat(chunks.getFirst().content()).contains("기간: 2027-12-14 ~ 2028-01-05");
		assertThat(chunks.getFirst().metadata().academicYear()).isEqualTo(2027);
	}

	@Test
	void ordinary_guides_and_incomplete_calendar_rows_keep_the_paragraph_processing() {
		for (String text : List.of("학사일정은 학교 홈페이지를 확인하세요.",
				"학사일정\n2026 년\n06-26 (금)\n06-29 (월)\n성적조회")) {
			assertThat(chunker.chunk(List.of(new ExtractedPage(1, text)), metadata))
					.allSatisfy(chunk -> assertThat(chunk.algorithmVersion()).isEqualTo("test-v1"));
		}
	}
}
