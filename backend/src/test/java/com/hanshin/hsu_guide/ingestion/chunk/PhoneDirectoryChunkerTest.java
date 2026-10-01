package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneDirectoryChunkerTest {

	private static final String HEADER = "소속 업무명 전화번호 실번호";

	@Test
	void other_document_types_use_the_paragraph_chunker() {
		List<ExtractedPage> pages = List.of(new ExtractedPage(1, HEADER + "\n감사실 감사실_담당 031-379-0111 1301"));

		List<DocumentChunkDraft> chunks = chunker(500).chunk(pages, metadata(DocumentType.GUIDE));

		assertThat(chunks).singleElement().satisfies(chunk -> {
			assertThat(chunk.algorithmVersion()).isEqualTo("test-v1");
			assertThat(chunk.content()).contains("감사실 감사실_담당 031-379-0111 1301");
		});
	}

	@Test
	void falls_back_when_the_directory_has_no_four_column_header() {
		List<ExtractedPage> pages = List.of(new ExtractedPage(1, "부서 전화\n감사실 031-379-0111"));

		List<DocumentChunkDraft> chunks = chunker(500).chunk(pages, metadata(DocumentType.PHONE_DIRECTORY));

		assertThat(chunks).singleElement()
				.extracting(DocumentChunkDraft::algorithmVersion).isEqualTo("test-v1");
	}

	@Test
	void labels_each_row_with_the_table_columns_and_keeps_its_page() {
		List<ExtractedPage> pages = List.of(
				new ExtractedPage(1, "기관을 선택하세요\n" + HEADER + "\n감사실 감사실_담당 031-379-0111 1301"),
				new ExtractedPage(2, HEADER + "\n교무혁신처 교무팀_학적담당 031-379-0022 6204-1"));

		List<DocumentChunkDraft> chunks = chunker(500).chunk(pages, metadata(DocumentType.PHONE_DIRECTORY));

		assertThat(chunks).extracting(DocumentChunkDraft::content).containsExactly(
				"기관을 선택하세요",
				"소속: 감사실\n업무명: 감사실_담당\n전화번호: 031-379-0111 | 실번호: 1301",
				"소속: 교무혁신처\n업무명: 교무팀_학적담당\n전화번호: 031-379-0022 | 실번호: 6204-1");
		assertThat(chunks).extracting(DocumentChunkDraft::heading)
				.containsExactly(null, "감사실 > 감사실_담당", "교무혁신처 > 교무팀_학적담당");
		assertThat(chunks).extracting(DocumentChunkDraft::pageStart).containsExactly(1, 1, 2);
		assertThat(chunks).extracting(DocumentChunkDraft::chunkIndex).containsExactly(0, 1, 2);
		assertThat(chunks.get(1).algorithmVersion()).isEqualTo(PhoneDirectoryChunker.ALGORITHM_VERSION);
	}

	@Test
	void joins_wrapped_cells_and_groups_consecutive_rows_of_the_same_duty() {
		List<ExtractedPage> pages = List.of(new ExtractedPage(1, String.join("\n",
				HEADER,
				"대외협력센터",
				"대외협력센터_기부금, 예산 담",
				"당",
				"031-379-0890 1317",
				"인권센터 인권센터_담당 031-379-0807 6125",
				"인권센터 인권센터_담당 031-379-0825 6125",
				"교무혁신처 교무팀_수업",
				"담당 031-379-0025 6204-1",
				"교무혁신처 교무팀_담당 031-379-0023 6204-1")));

		List<DocumentChunkDraft> chunks = chunker(500).chunk(pages, metadata(DocumentType.PHONE_DIRECTORY));

		assertThat(chunks).extracting(DocumentChunkDraft::content).containsExactly(
				"소속: 대외협력센터\n업무명: 대외협력센터_기부금, 예산 담당\n전화번호: 031-379-0890 | 실번호: 1317",
				"소속: 인권센터\n업무명: 인권센터_담당\n- 전화번호: 031-379-0807 | 실번호: 6125\n- 전화번호: 031-379-0825 | 실번호: 6125",
				"소속: 교무혁신처\n업무명: 교무팀_수업담당\n전화번호: 031-379-0025 | 실번호: 6204-1",
				"소속: 교무혁신처\n업무명: 교무팀_담당\n전화번호: 031-379-0023 | 실번호: 6204-1");
	}

	@Test
	void continues_a_cell_across_pages_and_keeps_rows_without_a_phone_number() {
		// Organizations are recognized from single-line rows or from starting several rows.
		List<ExtractedPage> pages = List.of(
				new ExtractedPage(1, String.join("\n", HEADER,
						"교무혁신처 교무팀_담당 031-379-0023 6204-1",
						"교무혁신처 수업담당: 국제관계학, AI빅데이터",
						"031-379-0490 6204")),
				new ExtractedPage(2, String.join("\n", HEADER,
						"비즈니스",
						"교무혁신처",
						"학적담당: 독일어, 영미",
						"031-379-0440 6204",
						"강사휴게실 강사휴게실 031-379-0282 3421",
						"강사휴게실 강사휴게실 18518-1",
						"우편취급국 우편취급국 031-379-0285 17102",
						"우편취급국 우편취급국 031-379-0268 17102",
						"통합상황실 후문 경비실 031-379-0072",
						"담당부서 : 사무처 시설자산팀 전화번호 : 031-379-0114",
						"Copyright 2017 Hanshin University.")));

		List<DocumentChunkDraft> chunks = chunker(500).chunk(pages, metadata(DocumentType.PHONE_DIRECTORY));

		assertThat(chunks).extracting(DocumentChunkDraft::heading).containsExactly(
				"교무혁신처 > 교무팀_담당",
				"교무혁신처 > 수업담당: 국제관계학, AI빅데이터비즈니스",
				"교무혁신처 > 학적담당: 독일어, 영미",
				"강사휴게실 > 강사휴게실",
				"우편취급국 > 우편취급국",
				"통합상황실 > 후문 경비실",
				null);
		assertThat(chunks.get(1).pageStart()).isEqualTo(1);
		assertThat(chunks.get(1).pageEnd()).isEqualTo(2);
		assertThat(chunks.get(3).content()).isEqualTo(
				"소속: 강사휴게실\n업무명: 강사휴게실\n- 전화번호: 031-379-0282 | 실번호: 3421\n- 실번호: 18518-1");
		assertThat(chunks.get(5).content()).isEqualTo("소속: 통합상황실\n업무명: 후문 경비실\n전화번호: 031-379-0072");
		assertThat(chunks.getLast().content())
				.isEqualTo("담당부서 : 사무처 시설자산팀 전화번호 : 031-379-0114\nCopyright 2017 Hanshin University.");
	}

	@Test
	void splits_a_long_group_and_repeats_its_organization_and_duty() {
		String rows = IntStream.range(0, 30)
				.mapToObj(index -> "학생지원처 진로취업팀_일반연구원 031-379-%04d 6105".formatted(index))
				.collect(Collectors.joining("\n"));
		List<ExtractedPage> pages = List.of(new ExtractedPage(1, HEADER + "\n" + rows));

		List<DocumentChunkDraft> chunks = chunker(120).chunk(pages, metadata(DocumentType.PHONE_DIRECTORY));

		assertThat(chunks).hasSizeGreaterThan(1).allSatisfy(chunk -> {
			assertThat(chunk.tokenCount()).isLessThanOrEqualTo(120);
			assertThat(chunk.content()).startsWith("소속: 학생지원처\n업무명: 진로취업팀_일반연구원\n- 전화번호: ");
		});
		assertThat(chunks.stream().mapToLong(chunk -> chunk.content().lines().filter(line -> line.startsWith("- ")).count()).sum())
				.isEqualTo(30);
	}

	private static PhoneDirectoryChunker chunker(int maxTokens) {
		ChunkTokenCounter counter = new JTokkitChunkTokenCounter();
		ChunkingProperties properties = new ChunkingProperties(maxTokens, 10, "test-v1");
		DocumentChunker paragraphs = new HeadingParagraphChunker(
				new StructuralTextParser(new HeadingDetector()), new TokenBoundTextSplitter(counter), counter, properties);
		return new PhoneDirectoryChunker(paragraphs, counter, properties);
	}

	private static ChunkMetadata metadata(DocumentType type) {
		return new ChunkMetadata(type, "전화번호", null, null, null, null, null, null, null, "https://www.hs.ac.kr");
	}
}
