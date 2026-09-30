package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ChunkingContractTest {

	@Test
	void preserves_complete_metadata_in_immutable_value() {
		ChunkMetadata metadata = metadata();

		assertThat(metadata).isEqualTo(new ChunkMetadata(
				DocumentType.GRADUATION_REQUIREMENTS,
				"졸업",
				"컴퓨터공학부",
				2025,
				2023,
				2025,
				LocalDate.of(2025, 3, 1),
				LocalDate.of(2026, 2, 28),
				"2025-1",
				"https://www.hs.ac.kr/source.pdf"));
	}

	@Test
	void preserves_nullable_metadata_values() {
		ChunkMetadata metadata = new ChunkMetadata(
				DocumentType.GUIDE, "휴학·복학", null, null, null, null,
				null, null, null, "https://www.hs.ac.kr/guide.pdf");

		assertThat(metadata.department()).isNull();
		assertThat(metadata.academicYear()).isNull();
		assertThat(metadata.admissionYearFrom()).isNull();
		assertThat(metadata.admissionYearTo()).isNull();
		assertThat(metadata.effectiveFrom()).isNull();
		assertThat(metadata.effectiveTo()).isNull();
		assertThat(metadata.revision()).isNull();
	}

	@Test
	void validates_document_chunk_draft_invariants() {
		ChunkMetadata metadata = metadata();

		assertThatIllegalArgumentException().isThrownBy(() ->
				new DocumentChunkDraft(" ", null, 1, 1, 0, 1, metadata, "v1"));
		assertThatIllegalArgumentException().isThrownBy(() ->
				new DocumentChunkDraft("본문", null, 1, 1, 0, 1, null, "v1"));
		assertThatIllegalArgumentException().isThrownBy(() ->
				new DocumentChunkDraft("본문", null, 1, 1, 0, 1, metadata, " "));
		assertThatIllegalArgumentException().isThrownBy(() ->
				new DocumentChunkDraft("본문", null, 1, 1, -1, 1, metadata, "v1"));
		assertThatIllegalArgumentException().isThrownBy(() ->
				new DocumentChunkDraft("본문", null, 1, 1, 0, -1, metadata, "v1"));
		assertThatIllegalArgumentException().isThrownBy(() ->
				new DocumentChunkDraft("본문", null, 0, 1, 0, 1, metadata, "v1"));
		assertThatIllegalArgumentException().isThrownBy(() ->
				new DocumentChunkDraft("본문", null, 2, 1, 0, 1, metadata, "v1"));
	}

	@Test
	void accepts_production_chunking_settings() {
		ChunkingProperties properties = new ChunkingProperties(500, 50, "heading-paragraph-v1");

		assertThat(properties.maxTokens()).isEqualTo(500);
		assertThat(properties.overlapTokens()).isEqualTo(50);
		assertThat(properties.algorithmVersion()).isEqualTo("heading-paragraph-v1");
	}

	@Test
	void rejects_invalid_chunking_settings() {
		assertThatIllegalArgumentException().isThrownBy(() -> new ChunkingProperties(0, 0, "v1"));
		assertThatIllegalArgumentException().isThrownBy(() -> new ChunkingProperties(10, -1, "v1"));
		assertThatIllegalArgumentException().isThrownBy(() -> new ChunkingProperties(10, 10, "v1"));
		assertThatIllegalArgumentException().isThrownBy(() -> new ChunkingProperties(10, 11, "v1"));
		assertThatIllegalArgumentException().isThrownBy(() -> new ChunkingProperties(10, 1, " "));
	}

	@Test
	void counts_korean_text_deterministically() {
		ChunkTokenCounter counter = new JTokkitChunkTokenCounter();

		int first = counter.count("제42조 졸업요건 컴퓨터공학부");
		int second = counter.count("제42조 졸업요건 컴퓨터공학부");

		assertThat(first).isPositive().isEqualTo(second);
	}

	private ChunkMetadata metadata() {
		return new ChunkMetadata(
				DocumentType.GRADUATION_REQUIREMENTS,
				"졸업",
				"컴퓨터공학부",
				2025,
				2023,
				2025,
				LocalDate.of(2025, 3, 1),
				LocalDate.of(2026, 2, 28),
				"2025-1",
				"https://www.hs.ac.kr/source.pdf");
	}
}
