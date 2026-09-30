package com.hanshin.hsu_guide.ingestion.pdf;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RealPdfTextExtractionTest {

	private static final Path DOCUMENTS = Path.of("..", "docs");

	private final PdfTextExtractor extractor = new PdfBoxTextExtractor();

	@Test
	void extracts_leave_and_return_sentences_from_actual_pages() throws IOException {
		List<ExtractedPage> leavePages = extract("휴학.pdf");
		List<ExtractedPage> returnPages = extract("복학.pdf");

		assertThat(leavePages.get(0).pageNumber()).isEqualTo(1);
		assertThat(singleLine(leavePages.get(0).text()))
				.contains("일반휴학은 1년 또는 1학기 단위로 실시하되")
				.contains("6학기");
		assertThat(returnPages.get(0).pageNumber()).isEqualTo(1);
		assertThat(singleLine(returnPages.get(0).text()))
				.contains("휴학자는 그 기간 만료 후 복학해야 합니다");
	}

	@Test
	void extracts_course_registration_heading_from_page_two() throws IOException {
		List<ExtractedPage> pages = extract("수강신청.pdf");

		assertThat(pages.get(1).pageNumber()).isEqualTo(2);
		assertThat(pages.get(1).text()).contains("폐강기준");
	}

	@Test
	void extracts_2019_to_2022_graduation_table_values_from_page_one() throws IOException {
		List<ExtractedPage> pages = extract("graduateCredit(졸업학점2019~2022학번).pdf");

		assertThat(pages.get(0).pageNumber()).isEqualTo(1);
		assertThat(pages.get(0).text())
				.contains("컴퓨터공학부")
				.contains("72")
				.contains("36")
				.contains("130");
	}

	@Test
	void preserves_year_pages_in_2023_to_2025_graduation_document() throws IOException {
		List<ExtractedPage> pages = extract("graduateCredit(졸업학점2023~2025학번).pdf");

		assertThat(pages).hasSize(3);
		assertThat(pages.get(0).text()).contains("2023");
		assertThat(pages.get(1).text()).contains("2024");
		assertThat(pages.get(2).text()).contains("2025");
	}

	@Test
	void does_not_copy_facing_page_text_in_spread_guidebook() throws IOException {
		List<ExtractedPage> pages = extract("2026 신편입생 대학생활 가이드북 - 내지(최종) 게시.pdf");
		String leaveApplicationPeriod = "① 신청 기간 : 1월, 3월, 7월, 9월 초";

		assertThat(singleLine(pages.get(39).text())).contains(leaveApplicationPeriod);
		assertThat(singleLine(pages.get(40).text()))
				.contains("군입대 휴학은 전역일로부터 1년 이내에 복학하는 것이 원칙입니다")
				.doesNotContain(leaveApplicationPeriod);
	}

	@Test
	void removes_nul_bullets_from_admissions_guide_application_page() throws IOException {
		List<ExtractedPage> pages = extract("2026_한신대_정시신입생_모집요강.pdf");

		assertThat(pages).hasSize(29);
		assertThat(pages).allSatisfy(page -> assertThat(page.text()).doesNotContain("\u0000"));
		assertThat(singleLine(pages.get(6).text())).contains("입학원서 접수기간");
	}

	private List<ExtractedPage> extract(String fileName) throws IOException {
		return extractor.extract(Files.readAllBytes(DOCUMENTS.resolve(fileName)));
	}

	private String singleLine(String text) {
		return text.replaceAll("\\s+", " ");
	}
}
