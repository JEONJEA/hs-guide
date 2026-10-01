package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;
import com.hanshin.hsu_guide.ingestion.pdf.PdfBoxTextExtractor;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Rows checked against the rendered PDF pages (docs/교내 전화번호.pdf, 17 pages). */
class PhoneDirectoryRealPdfTest {

	private static final Path PDF = Path.of("..", "docs", "교내 전화번호.pdf");

	@Test
	void keeps_organization_duty_phone_and_room_of_each_row_together() throws IOException {
		List<DocumentChunkDraft> chunks = chunk();

		assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.tokenCount()).isLessThanOrEqualTo(500));
		assertThat(chunk(chunks, "인권센터 > 인권센터_담당"))
				.satisfies(chunk -> assertThat(chunk.pageStart()).isEqualTo(2))
				.extracting(DocumentChunkDraft::content).isEqualTo("""
						소속: 인권센터
						업무명: 인권센터_담당
						- 전화번호: 031-379-0807 | 실번호: 6125
						- 전화번호: 031-379-0825 | 실번호: 6125""");
		assertThat(chunk(chunks, "교무혁신처 > 교무팀_학적담당"))
				.satisfies(chunk -> assertThat(chunk.pageStart()).isEqualTo(3))
				.extracting(DocumentChunkDraft::content).asString()
				.endsWith("전화번호: 031-379-0022 | 실번호: 6204-1");
		assertThat(chunk(chunks, "학생지원처 > 학생복지팀_보건실"))
				.satisfies(chunk -> assertThat(chunk.pageStart()).isEqualTo(6))
				.extracting(DocumentChunkDraft::content).asString()
				.endsWith("전화번호: 031-379-0775 | 실번호: 17106");
		assertThat(chunk(chunks, "교무혁신처 > 수업담당: 사복, 재활, 특체, AI시니어(융), 휴먼서비스계열,재활학과(대)"))
				.satisfies(chunk -> assertThat(chunk.pageStart()).isEqualTo(5))
				.extracting(DocumentChunkDraft::content).asString()
				.endsWith("전화번호: 031-379-0510 | 실번호: 6204");
	}

	@Test
	void joins_wrapped_cells_and_a_cell_continued_on_the_next_page() throws IOException {
		List<DocumentChunkDraft> chunks = chunk();

		assertThat(chunk(chunks, "대외협력센터 > 대외협력센터_기부금, 예산 담당").content())
				.contains("031-379-0890 | 실번호: 1317");
		// The last row of page 4 continues with "비즈니스" above the repeated header of page 5.
		assertThat(chunk(chunks, "교무혁신처 > 수업담당: 국제관계학, 공공인재빅더에터융합학, AI빅데이터비즈니스"))
				.satisfies(chunk -> assertThat(chunk.pageStart()).isEqualTo(4))
				.satisfies(chunk -> assertThat(chunk.pageEnd()).isEqualTo(5));
		assertThat(chunk(chunks, "강사휴게실 > 강사휴게실").content())
				.contains("- 전화번호: 031-379-0282 | 실번호: 3421", "- 실번호: 18518-1");
	}

	@Test
	void keeps_navigation_and_footer_outside_of_rows() throws IOException {
		List<DocumentChunkDraft> chunks = chunk();

		assertThat(chunks.getFirst().pageStart()).isEqualTo(1);
		assertThat(chunks.getFirst().algorithmVersion()).isEqualTo("test-v1");
		assertThat(chunks.getLast().content()).contains("담당부서 : 사무처 시설자산팀 전화번호 : 031-379-0114");
		assertThat(chunks.getLast().pageStart()).isEqualTo(17);
		assertThat(chunks).extracting(DocumentChunkDraft::chunkIndex)
				.containsExactlyElementsOf(java.util.stream.IntStream.range(0, chunks.size()).boxed().toList());
		assertThat(chunks.stream().filter(chunk -> chunk.algorithmVersion().equals(PhoneDirectoryChunker.ALGORITHM_VERSION)))
				.hasSizeGreaterThan(100);
	}

	private static List<DocumentChunkDraft> chunk() throws IOException {
		assumeTrue(Files.exists(PDF), "교내 전화번호 PDF is a local, untracked source document");
		List<ExtractedPage> pages = new PdfBoxTextExtractor().extract(Files.readAllBytes(PDF));
		assertThat(pages).hasSize(17);
		ChunkTokenCounter counter = new JTokkitChunkTokenCounter();
		ChunkingProperties properties = new ChunkingProperties(500, 50, "test-v1");
		DocumentChunker paragraphs = new HeadingParagraphChunker(
				new StructuralTextParser(new HeadingDetector()), new TokenBoundTextSplitter(counter), counter, properties);
		return new PhoneDirectoryChunker(paragraphs, counter, properties).chunk(pages, new ChunkMetadata(
				DocumentType.PHONE_DIRECTORY, "전화번호", null, null, null, null, null, null, null, "https://www.hs.ac.kr"));
	}

	private static DocumentChunkDraft chunk(List<DocumentChunkDraft> chunks, String heading) {
		List<DocumentChunkDraft> matches = chunks.stream().filter(chunk -> heading.equals(chunk.heading())).toList();
		assertThat(matches).as(heading).hasSize(1);
		return matches.getFirst();
	}
}
