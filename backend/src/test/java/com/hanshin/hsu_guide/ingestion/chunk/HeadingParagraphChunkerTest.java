package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class HeadingParagraphChunkerTest {

	private final ChunkTokenCounter counter = new JTokkitChunkTokenCounter();

	@Test
	void keeps_heading_and_first_body_in_same_chunk() {
		DocumentChunker chunker = chunker(500, 50);

		List<DocumentChunkDraft> chunks = chunker.chunk(
				List.of(new ExtractedPage(1, "제42조 졸업요건\n졸업에 필요한 학점을 충족해야 합니다.")),
				metadata());

		assertThat(chunks).hasSize(1);
		assertThat(chunks.get(0).heading()).isEqualTo("제42조 졸업요건");
		assertThat(chunks.get(0).content())
				.contains("제42조 졸업요건")
				.contains("졸업에 필요한 학점을 충족해야 합니다.");
	}

	@Test
	void never_exceeds_max_tokens_and_reports_exact_count() {
		DocumentChunker chunker = chunker(500, 50);
		String longBody = "컴퓨터공학부 졸업요건을 확인합니다. ".repeat(600);

		List<DocumentChunkDraft> chunks = chunker.chunk(
				List.of(new ExtractedPage(1, "제42조 졸업요건\n" + longBody)),
				metadata());

		assertThat(chunks).hasSizeGreaterThan(1);
		assertThat(chunks).allSatisfy(chunk -> {
			int actual = counter.count(chunk.content());
			assertThat(actual).isEqualTo(chunk.tokenCount());
			assertThat(actual).isLessThanOrEqualTo(500);
		});
	}

	@Test
	void assigns_zero_based_indexes() {
		DocumentChunker chunker = chunker(30, 5);
		String body = "첫 문단입니다. ".repeat(80);

		List<DocumentChunkDraft> chunks = chunker.chunk(
				List.of(new ExtractedPage(1, "제1조 목적\n" + body)),
				metadata());

		assertThat(chunks).hasSizeGreaterThan(2);
		assertThat(chunks).extracting(DocumentChunkDraft::chunkIndex)
				.containsExactlyElementsOf(java.util.stream.IntStream.range(0, chunks.size()).boxed().toList());
	}

	@Test
	void copies_metadata_and_algorithm_version_to_every_chunk() {
		ChunkMetadata metadata = metadata();
		DocumentChunker chunker = chunker(30, 5);
		String body = "적용 학번을 확인합니다. ".repeat(80);

		List<DocumentChunkDraft> chunks = chunker.chunk(
				List.of(new ExtractedPage(1, "제1조 적용범위\n" + body)),
				metadata);

		assertThat(chunks).allSatisfy(chunk -> {
			assertThat(chunk.metadata()).isEqualTo(metadata);
			assertThat(chunk.algorithmVersion()).isEqualTo("heading-paragraph-v1");
		});
	}

	@Test
	void adds_at_most_configured_overlap_within_total_limit() {
		String first = "첫 번째 근거 문장입니다.";
		String overlap = "두 번째 핵심 문장입니다.";
		String next = "세 번째 후속 문장입니다.";
		String heading = "제1조 목적";
		int maxTokens = counter.count(heading + "\n\n" + first + "\n\n" + overlap);
		int overlapTokens = counter.count(overlap);
		DocumentChunker chunker = chunker(maxTokens, overlapTokens);

		List<DocumentChunkDraft> chunks = chunker.chunk(
				List.of(new ExtractedPage(1,
						heading + "\n" + first + "\n\n" + overlap + "\n\n" + next)),
				metadata());

		assertThat(chunks).hasSize(2);
		assertThat(chunks.get(0).content()).contains(overlap);
		assertThat(chunks.get(1).content()).contains(overlap).contains(next);
		assertThat(counter.count(overlap)).isLessThanOrEqualTo(overlapTokens);
		assertThat(chunks).allSatisfy(chunk ->
				assertThat(chunk.tokenCount()).isLessThanOrEqualTo(maxTokens));
	}

	@Test
	void does_not_carry_overlap_across_heading_boundary() {
		DocumentChunker chunker = chunker(40, 8);

		List<DocumentChunkDraft> chunks = chunker.chunk(List.of(new ExtractedPage(1, """
				제1조 목적
				이전 조항에만 있는 문장입니다.

				제2조 범위
				새 조항에만 있는 문장입니다.
				""")), metadata());

		DocumentChunkDraft secondHeadingChunk = chunks.stream()
				.filter(chunk -> "제2조 범위".equals(chunk.heading()))
				.findFirst()
				.orElseThrow();
		assertThat(secondHeadingChunk.content())
				.contains("새 조항에만 있는 문장입니다.")
				.doesNotContain("이전 조항에만 있는 문장입니다.");
	}

	@Test
	void preserves_page_range_including_overlap() {
		String heading = "제1조 목적";
		String filler = "열두 번째 페이지의 앞 근거를 충분히 채웁니다. ".repeat(8);
		String pageTwelve = "열두 번째 페이지의 마지막 근거입니다.";
		String pageThirteen = "열세 번째 페이지 후속 내용입니다.";
		int maxTokens = counter.count(heading + "\n\n" + filler + "\n\n" + pageTwelve);
		int overlapTokens = counter.count(pageTwelve);
		DocumentChunker chunker = chunker(maxTokens, overlapTokens);
		List<ExtractedPage> pages = new ArrayList<>();
		for (int page = 1; page <= 11; page++) {
			pages.add(new ExtractedPage(page, ""));
		}
		pages.add(new ExtractedPage(12, heading + "\n" + filler + "\n\n" + pageTwelve));
		pages.add(new ExtractedPage(13, pageThirteen));

		List<DocumentChunkDraft> chunks = chunker.chunk(pages, metadata());

		assertThat(chunks).hasSize(2);
		assertThat(chunks.get(1).content()).contains(pageTwelve).contains(pageThirteen);
		assertThat(chunks.get(1).pageStart()).isEqualTo(12);
		assertThat(chunks.get(1).pageEnd()).isEqualTo(13);
	}

	@Test
	void is_deterministic_for_same_input_and_settings() {
		DocumentChunker chunker = chunker(35, 6);
		List<ExtractedPage> pages = List.of(new ExtractedPage(
				1, "제1조 목적\n결정적인 결과를 생성합니다. ".repeat(30)));

		List<DocumentChunkDraft> first = chunker.chunk(pages, metadata());
		List<DocumentChunkDraft> second = chunker.chunk(pages, metadata());

		assertThat(first).isEqualTo(second);
	}

	@Test
	void validates_page_sequence_and_required_metadata() {
		DocumentChunker chunker = chunker(50, 5);
		ChunkMetadata metadata = metadata();

		assertThat(chunker.chunk(List.of(), metadata)).isEmpty();
		org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
				.isThrownBy(() -> chunker.chunk(null, metadata));
		org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
				.isThrownBy(() -> chunker.chunk(java.util.Collections.singletonList(null), metadata));
		org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
				.isThrownBy(() -> chunker.chunk(List.of(new ExtractedPage(1, "본문입니다.")), null));
		org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
				.isThrownBy(() -> chunker.chunk(List.of(new ExtractedPage(0, "본문입니다.")), metadata));
		org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
				.isThrownBy(() -> chunker.chunk(List.of(
						new ExtractedPage(1, "첫째"), new ExtractedPage(1, "중복")), metadata));
		org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
				.isThrownBy(() -> chunker.chunk(List.of(
						new ExtractedPage(1, "첫째"), new ExtractedPage(3, "누락")), metadata));
		org.assertj.core.api.Assertions.assertThatIllegalArgumentException()
				.isThrownBy(() -> chunker.chunk(List.of(
						new ExtractedPage(2, "둘째"), new ExtractedPage(1, "역순")), metadata));
	}

	@Test
	void chunks_oversized_heading_without_corrupting_unicode() {
		String heading = "제1조 " + "가😀".repeat(180);
		DocumentChunker chunker = chunker(500, 50);

		List<DocumentChunkDraft> chunks = chunker.chunk(
				List.of(new ExtractedPage(1, heading)), metadata());

		assertThat(chunks).hasSizeGreaterThan(1);
		assertThat(chunks.stream().map(DocumentChunkDraft::content).reduce("", String::concat))
				.isEqualTo(heading);
		assertThat(chunks).allSatisfy(chunk -> {
			assertThat(chunk.heading()).isEqualTo(heading);
			assertThat(chunk.tokenCount()).isLessThanOrEqualTo(500);
			assertThat(hasUnpairedSurrogate(chunk.content())).isFalse();
		});
	}

	@Test
	void keeps_body_after_oversized_heading() {
		String heading = "제1조 " + "가😀".repeat(180);
		String body = "후속 본문입니다.";
		DocumentChunker chunker = chunker(500, 50);

		List<DocumentChunkDraft> chunks = chunker.chunk(
				List.of(new ExtractedPage(1, heading + "\n" + body)), metadata());

		assertThat(chunks).allSatisfy(chunk ->
				assertThat(chunk.tokenCount()).isLessThanOrEqualTo(500));
		assertThat(chunks).anySatisfy(chunk -> assertThat(chunk.content()).contains(body));
	}

	@Test
	void narrows_admission_years_per_appendix_table_page() {
		ChunkMetadata documentMetadata = metadata().withAdmissionYears(2019, 2022);
		DocumentChunker chunker = chunker(500, 50);

		List<DocumentChunkDraft> chunks = chunker.chunk(List.of(
				new ExtractedPage(1, "(별표1-19) 학부•전공별 최소 전공 이수학점 현황(2019학번부터 적용)\n컴퓨터공학부 72 36 130"),
				new ExtractedPage(2, "(별표1-21) 학부⦁전공별 최소 전공 이수학점현황(2021학번부터 적용)\n컴퓨터공학부 72 36 130")),
				documentMetadata);

		assertThat(chunks).hasSize(2);
		assertThat(chunks).extracting(DocumentChunkDraft::pageStart).containsExactly(1, 2);
		assertThat(chunks.get(0).metadata()).isEqualTo(documentMetadata.withAdmissionYears(2019, 2020));
		assertThat(chunks.get(1).metadata()).isEqualTo(documentMetadata.withAdmissionYears(2021, 2022));
		assertThat(chunks.get(1).content()).startsWith("(별표1-21)");
	}

	private DocumentChunker chunker(int maxTokens, int overlapTokens) {
		return new HeadingParagraphChunker(
				new StructuralTextParser(new HeadingDetector()),
				new TokenBoundTextSplitter(counter),
				counter,
				new ChunkingProperties(maxTokens, overlapTokens, "heading-paragraph-v1"));
	}

	private ChunkMetadata metadata() {
		return new ChunkMetadata(
				DocumentType.GRADUATION_REQUIREMENTS,
				"졸업",
				"컴퓨터공학부",
				2025,
				2023,
				2025,
				null,
				null,
				null,
				"https://www.hs.ac.kr/graduation.pdf");
	}

	private boolean hasUnpairedSurrogate(String text) {
		for (int index = 0; index < text.length(); index++) {
			char current = text.charAt(index);
			if (Character.isHighSurrogate(current)) {
				if (index + 1 >= text.length() || !Character.isLowSurrogate(text.charAt(index + 1))) {
					return true;
				}
				index++;
			}
			else if (Character.isLowSurrogate(current)) {
				return true;
			}
		}
		return false;
	}
}
