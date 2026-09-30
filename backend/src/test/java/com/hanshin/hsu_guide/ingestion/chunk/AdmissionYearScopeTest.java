package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AdmissionYearScopeTest {

	@Test
	void eachTableAppliesUntilTheYearBeforeTheNextTable() {
		ChunkMetadata document = metadata(2019, 2022);
		List<DocumentChunkDraft> chunks = List.of(
				chunk(0, "(별표1-19) 현황(2019학번부터 적용)", document),
				chunk(1, "(별표1-20) 현황(2020학번부터 적용)", document),
				chunk(2, "(별표1-20) 현황(2020학번부터 적용)", document),
				chunk(3, "(별표1-22) 현황(2022학번부터 적용)", document));

		List<DocumentChunkDraft> narrowed = AdmissionYearScope.narrow(chunks, document);

		assertThat(narrowed).extracting(chunk -> chunk.metadata().admissionYearFrom())
				.containsExactly(2019, 2020, 2020, 2022);
		assertThat(narrowed).extracting(chunk -> chunk.metadata().admissionYearTo())
				.containsExactly(2019, 2021, 2021, 2022);
	}

	@Test
	void keepsChunksWithoutYearHeadingAndOpenEndedLastTable() {
		ChunkMetadata document = metadata(2023, null);
		DocumentChunkDraft intro = chunk(0, "제1조 목적", document);
		List<DocumentChunkDraft> narrowed = AdmissionYearScope.narrow(List.of(
				intro,
				chunk(1, "(별표 1-23) 현황(2023학번부터 적용)", document),
				chunk(2, "(별표 1-25) 현황(2025학번부터 적용)", document)), document);

		assertThat(narrowed.get(0)).isSameAs(intro);
		assertThat(narrowed.get(1).metadata()).isEqualTo(document.withAdmissionYears(2023, 2024));
		assertThat(narrowed.get(2).metadata()).isEqualTo(document.withAdmissionYears(2025, null));
	}

	@Test
	void neverWidensTheDocumentRange() {
		ChunkMetadata document = metadata(2026, 2026);
		List<DocumentChunkDraft> narrowed = AdmissionYearScope.narrow(List.of(
				chunk(0, "(별표 1-24) 현황(2024학번부터 적용)", document),
				chunk(1, "(별표 1-30) 현황(2030학번부터 적용)", document)), document);

		assertThat(narrowed.get(0).metadata()).isEqualTo(document.withAdmissionYears(2026, 2026));
		assertThat(narrowed.get(1).metadata()).isEqualTo(document);
	}

	@Test
	void returnsInputWhenNoHeadingDeclaresAnAdmissionYear() {
		ChunkMetadata document = metadata(null, null);
		List<DocumentChunkDraft> chunks = List.of(chunk(0, "1. 휴학 신청", document), chunk(1, null, document));

		assertThat(AdmissionYearScope.narrow(chunks, document)).isSameAs(chunks);
	}

	private static DocumentChunkDraft chunk(int index, String heading, ChunkMetadata metadata) {
		return new DocumentChunkDraft("본문 " + index, heading, index + 1, index + 1, index, 3, metadata, "test");
	}

	private static ChunkMetadata metadata(Integer admissionYearFrom, Integer admissionYearTo) {
		return new ChunkMetadata(
				DocumentType.GRADUATION_REQUIREMENTS, "졸업", null, null,
				admissionYearFrom, admissionYearTo, null, null, null, "https://www.hs.ac.kr/graduation.pdf");
	}
}
