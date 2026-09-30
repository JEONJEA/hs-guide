package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class StructuralTextParserTest {

	private final StructuralTextParser parser = new StructuralTextParser(new HeadingDetector());

	@Test
	void keeps_article_heading_with_following_paragraph() {
		List<TextUnit> units = parser.parse(List.of(
				new ExtractedPage(1, "제42조 졸업요건\n졸업에 필요한 학점입니다.")));

		assertThat(units).hasSize(2);
		assertThat(units.get(0)).isEqualTo(new TextUnit("제42조 졸업요건", "제42조 졸업요건", 1, 1, true));
		assertThat(units.get(1)).isEqualTo(new TextUnit("졸업에 필요한 학점입니다.", "제42조 졸업요건", 1, 1, false));
	}

	@Test
	void recognizes_numbered_heading_but_keeps_unmarked_short_lines_as_body() {
		List<TextUnit> units = parser.parse(List.of(new ExtractedPage(1, """
				1. 수강신청
				신청 절차입니다.

				폐강기준
				수강 인원이 부족하면 폐강합니다.
				""")));

		assertThat(units).extracting(TextUnit::headingBoundary)
				.containsExactly(true, false, false);
		assertThat(units.get(1).heading()).isEqualTo("1. 수강신청");
		assertThat(units.get(2).heading()).isEqualTo("1. 수강신청");
		assertThat(units.get(2).text()).isEqualTo("폐강기준\n수강 인원이 부족하면 폐강합니다.");
	}

	@Test
	void keeps_short_table_cells_in_one_body_unit() {
		String table = """
				AI·SW계열
				AI·SW
				AI·SW학
				소프트웨어 인공지능 데이터사이언스
				36 24 60 15 24 36 130
				""".strip();

		List<TextUnit> units = parser.parse(List.of(new ExtractedPage(1, table)));

		assertThat(units).containsExactly(new TextUnit(table, null, 1, 1, false));
	}

	@Test
	void keeps_unmarked_process_label_with_its_details() {
		String process = """
				복학 신청
				인터넷으로만 신청
				별도 구비서류 없음
				""".strip();

		List<TextUnit> units = parser.parse(List.of(new ExtractedPage(1, process)));

		assertThat(units).containsExactly(new TextUnit(process, null, 1, 1, false));
	}

	@Test
	void does_not_promote_long_sentence_to_heading() {
		String longSentence = "이 문장은 제목이 아니라 충분히 긴 본문으로 처리되어야 하므로 사십 자를 확실하게 넘도록 내용을 더 작성한다";

		List<TextUnit> units = parser.parse(List.of(new ExtractedPage(1, longSentence)));

		assertThat(units).containsExactly(new TextUnit(longSentence, null, 1, 1, false));
	}

	@Test
	void preserves_source_page_on_every_unit() {
		List<TextUnit> units = parser.parse(List.of(
				new ExtractedPage(1, "제1조 목적\n첫 페이지 본문입니다."),
				new ExtractedPage(2, "둘째 페이지 본문입니다.")));

		assertThat(units).extracting(TextUnit::pageStart).containsExactly(1, 1, 2);
		assertThat(units).extracting(TextUnit::pageEnd).containsExactly(1, 1, 2);
		assertThat(units.get(2).heading()).isEqualTo("제1조 목적");
	}

	@Test
	void recognizes_appendix_table_title_as_heading_for_following_rows() {
		List<TextUnit> units = parser.parse(List.of(new ExtractedPage(3, """
				(별표1-21) 학부⦁전공별 최소 전공 이수학점현황(2021학번부터 적용)
				컴퓨터공학부
				72
				36
				130
				""")));

		assertThat(units).extracting(TextUnit::headingBoundary).containsExactly(true, false);
		assertThat(units.get(1).heading())
				.isEqualTo("(별표1-21) 학부⦁전공별 최소 전공 이수학점현황(2021학번부터 적용)");
		assertThat(new HeadingDetector().isHeading("(별표 1-23) 계열·전공별 최소 전공 이수학점 현황(2023학번부터 적용)"))
				.isTrue();
	}

	@Test
	void does_not_treat_date_lines_as_numbered_headings() {
		HeadingDetector detector = new HeadingDetector();

		assertThat(detector.isHeading("2025. 12. 29(월) 09:00")).isFalse();
		assertThat(detector.isHeading("12. 31(수) 18:00까지")).isFalse();
		assertThat(detector.isHeading("2026. 1. 14(수) 17:00까지")).isFalse();
		assertThat(detector.isHeading("3. 합격자 발표 및 등록")).isTrue();
		assertThat(detector.isHeading("1.2 적용 범위")).isTrue();
		assertThat(detector.isHeading("(3) 신청 방법")).isTrue();
	}

	@Test
	void treats_only_ganada_sequence_as_korean_list_marker() {
		HeadingDetector detector = new HeadingDetector();

		assertThat(detector.isHeading("가. 신청 기간")).isTrue();
		assertThat(detector.isHeading("하) 유의사항")).isTrue();
		assertThat(detector.isHeading("함.  ※자격증관")).isFalse();
		assertThat(detector.isHeading("됨. 교양필수")).isFalse();
	}

	@Test
	void does_not_promote_long_numbered_prose_or_numeric_table_row() {
		String numberedProse = "1. 이 문장은 번호로 시작하지만 제목이 아니라 충분히 긴 일반 본문 문장이므로 제목으로 분류하면 안 됩니다.";
		String numericRow = "2023 72 36 130";

		List<TextUnit> units = parser.parse(List.of(new ExtractedPage(
				1, numberedProse + "\n\n" + numericRow + "\n다음 표 설명입니다.")));

		assertThat(units).noneMatch(TextUnit::headingBoundary);
		assertThat(units).allSatisfy(unit -> assertThat(unit.heading()).isNull());
	}
}
