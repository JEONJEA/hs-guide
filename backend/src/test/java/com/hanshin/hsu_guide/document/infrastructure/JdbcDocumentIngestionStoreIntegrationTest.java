package com.hanshin.hsu_guide.document.infrastructure;

import com.hanshin.hsu_guide.PostgresIntegrationTestSupport;
import com.hanshin.hsu_guide.document.domain.DocumentCreateCommand;
import com.hanshin.hsu_guide.document.domain.DocumentStatus;
import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.document.domain.RegisteredDocument;
import com.hanshin.hsu_guide.ingestion.application.DocumentIngestionStore;
import com.hanshin.hsu_guide.ingestion.application.EmbeddedDocumentChunk;
import com.hanshin.hsu_guide.ingestion.chunk.ChunkMetadata;
import com.hanshin.hsu_guide.ingestion.chunk.DocumentChunkDraft;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class JdbcDocumentIngestionStoreIntegrationTest extends PostgresIntegrationTestSupport {

	@Autowired
	private DocumentIngestionStore store;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void cleanDatabase() {
		jdbcTemplate.update("DELETE FROM documents");
	}

	@Test
	void retriesFailureWithOneConcurrentWinnerAndFencesOldWorkers() throws Exception {
		var original = store.createProcessing(command("a".repeat(64)));
		store.fail(original.id(), original.processingAttempt(), "EMBEDDING_UNAVAILABLE");
		try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
			var start = new java.util.concurrent.CountDownLatch(1);
			java.util.concurrent.Callable<RegisteredDocument> claim = () -> {
				start.await();
				try { return store.createProcessing(command("a".repeat(64))); }
				catch (com.hanshin.hsu_guide.document.application.DuplicateDocumentException expected) { return null; }
			};
			var first = executor.submit(claim);
			var second = executor.submit(claim);
			start.countDown();
			var winners = java.util.stream.Stream.of(first.get(), second.get()).filter(java.util.Objects::nonNull).toList();
			assertThat(winners).hasSize(1);
			var retry = winners.getFirst();
			assertThat(retry.id()).isEqualTo(original.id());
			assertThat(retry.processingAttempt()).isEqualTo(2);
			assertThatThrownBy(() -> store.complete(original.id(), original.processingAttempt(), 1,
					List.of(embeddedChunk(0, "stale", null, 1, 1, 1, 1))))
					.isInstanceOf(IllegalStateException.class);
			store.fail(original.id(), original.processingAttempt(), "STALE_FAILURE");
			var ready = store.complete(retry.id(), retry.processingAttempt(), 1,
					List.of(embeddedChunk(0, "fresh", null, 1, 1, 1, 1)));
			assertThat(ready.status()).isEqualTo(DocumentStatus.READY);
			assertThatThrownBy(() -> store.createProcessing(command("a".repeat(64))))
					.isInstanceOf(com.hanshin.hsu_guide.document.application.DuplicateDocumentException.class);
		}
	}

	@Test
	void reclaimsOnlyExpiredProcessingAndRemovesPartialChunks() {
		var original = store.createProcessing(command("b".repeat(64)));
		assertThatThrownBy(() -> store.createProcessing(command("b".repeat(64))))
				.isInstanceOf(com.hanshin.hsu_guide.document.application.DuplicateDocumentException.class);
		insertPartialChunk(original.id());
		jdbcTemplate.update("UPDATE documents SET processing_started_at = CURRENT_TIMESTAMP - INTERVAL '31 minutes' WHERE id = ?", original.id());
		var retry = store.createProcessing(command("b".repeat(64)));
		assertThat(retry.processingAttempt()).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM document_chunks WHERE document_id = ?", Integer.class, original.id())).isZero();
		store.fail(original.id(), original.processingAttempt(), "OLD");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM documents WHERE id = ?", String.class, original.id())).isEqualTo("PROCESSING");
	}

	@Test
	void creates_processing_document_in_its_own_transaction() {
		RegisteredDocument created = store.createProcessing(command("1".repeat(64)));

		assertThat(created.status()).isEqualTo(DocumentStatus.PROCESSING);
		assertThat(created.pageCount()).isNull();
		assertThat(created.chunkCount()).isZero();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT status FROM documents WHERE id = ?",
				String.class,
				created.id())).isEqualTo("PROCESSING");
	}

	@Test
	void stores_all_chunks_and_completes_document_atomically() {
		RegisteredDocument created = store.createProcessing(command("2".repeat(64)));
		List<EmbeddedDocumentChunk> chunks = List.of(
				embeddedChunk(0, "first content", "제1조 목적", 1, 1, 3, 1.0f),
				embeddedChunk(1, "second content", null, 1, 2, 4, 2.0f));

		RegisteredDocument completed = store.complete(created.id(), created.processingAttempt(), 2, chunks);

		assertThat(completed.status()).isEqualTo(DocumentStatus.READY);
		assertThat(completed.pageCount()).isEqualTo(2);
		assertThat(completed.chunkCount()).isEqualTo(2);
		List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
				SELECT chunk_index, content, heading, page_start, page_end, token_count,
				       metadata ->> 'documentType' AS document_type,
				       metadata ->> 'department' AS department,
				       metadata ->> 'algorithmVersion' AS algorithm_version,
				       vector_dims(embedding) AS dimensions
				FROM document_chunks
				WHERE document_id = ?
				ORDER BY chunk_index
				""", created.id());
		assertThat(rows).hasSize(2);
		assertThat(rows.get(0))
				.containsEntry("chunk_index", 0)
				.containsEntry("content", "first content")
				.containsEntry("heading", "제1조 목적")
				.containsEntry("page_start", 1)
				.containsEntry("page_end", 1)
				.containsEntry("token_count", 3)
				.containsEntry("document_type", "GRADUATION_REQUIREMENTS")
				.containsEntry("department", "컴퓨터공학부")
				.containsEntry("algorithm_version", "heading-paragraph-v1")
				.containsEntry("dimensions", 1536);
		assertThat(rows.get(1))
				.containsEntry("chunk_index", 1)
				.containsEntry("page_end", 2)
				.containsEntry("dimensions", 1536);
	}

	@Test
	void rolls_back_all_chunks_and_ready_transition_when_batch_insert_fails() {
		RegisteredDocument created = store.createProcessing(command("3".repeat(64)));
		List<EmbeddedDocumentChunk> duplicateIndexes = List.of(
				embeddedChunk(0, "first content", null, 1, 1, 3, 1.0f),
				embeddedChunk(0, "duplicate index", null, 1, 1, 3, 2.0f));

		assertThatThrownBy(() -> store.complete(created.id(), created.processingAttempt(), 1, duplicateIndexes))
				.isInstanceOf(RuntimeException.class);

		Map<String, Object> document = jdbcTemplate.queryForMap(
				"SELECT status, page_count FROM documents WHERE id = ?",
				created.id());
		assertThat(document).containsEntry("status", "PROCESSING");
		assertThat(document.get("page_count")).isNull();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM document_chunks WHERE document_id = ?",
				Integer.class,
				created.id())).isZero();
	}

	@Test
	void marks_processing_document_failed_and_removes_chunks() {
		RegisteredDocument created = store.createProcessing(command("4".repeat(64)));
		insertPartialChunk(created.id());

		store.fail(created.id(), created.processingAttempt(), "EMBEDDING_UNAVAILABLE");

		Map<String, Object> document = jdbcTemplate.queryForMap(
				"SELECT status, failure_reason, page_count FROM documents WHERE id = ?",
				created.id());
		assertThat(document)
				.containsEntry("status", "FAILED")
				.containsEntry("failure_reason", "EMBEDDING_UNAVAILABLE");
		assertThat(document.get("page_count")).isNull();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM document_chunks WHERE document_id = ?",
				Integer.class,
				created.id())).isZero();
	}

	@Test
	void does_not_transition_non_processing_document() {
		RegisteredDocument created = store.createProcessing(command("5".repeat(64)));
		store.complete(created.id(), created.processingAttempt(), 1, List.of(
				embeddedChunk(0, "ready content", null, 1, 1, 2, 1.0f)));

		store.fail(created.id(), created.processingAttempt(), "SHOULD_NOT_APPLY");

		Map<String, Object> document = jdbcTemplate.queryForMap(
				"SELECT status, failure_reason, page_count FROM documents WHERE id = ?",
				created.id());
		assertThat(document)
				.containsEntry("status", "READY")
				.containsEntry("page_count", 1);
		assertThat(document.get("failure_reason")).isNull();
		assertThat(jdbcTemplate.queryForObject(
				"SELECT count(*) FROM document_chunks WHERE document_id = ?",
				Integer.class,
				created.id())).isEqualTo(1);
	}

	@Test
	void replaces_chunks_and_type_of_ready_document_in_one_transaction() {
		RegisteredDocument created = store.createProcessing(command("5".repeat(64)));
		store.complete(created.id(), created.processingAttempt(), 2, List.of(
				embeddedChunk(0, "old first", null, 1, 1, 3, 1.0f),
				embeddedChunk(1, "old second", null, 2, 2, 3, 2.0f)));

		RegisteredDocument reindexed = store.replaceReadyChunks(created.id(), DocumentType.PHONE_DIRECTORY, 2,
				List.of(embeddedChunk(0, "소속: 인권센터", "인권센터 > 인권센터_담당", 2, 2, 5, 3.0f)));

		assertThat(reindexed.status()).isEqualTo(DocumentStatus.READY);
		assertThat(reindexed.chunkCount()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForList("SELECT content FROM document_chunks WHERE document_id = ?",
				String.class, created.id())).containsExactly("소속: 인권센터");
		assertThat(jdbcTemplate.queryForObject("SELECT document_type FROM documents WHERE id = ?",
				String.class, created.id())).isEqualTo("PHONE_DIRECTORY");
	}

	@Test
	void keeps_previous_chunks_and_type_when_replacement_fails() {
		RegisteredDocument created = store.createProcessing(command("6".repeat(64)));
		store.complete(created.id(), created.processingAttempt(), 1, List.of(
				embeddedChunk(0, "old content", null, 1, 1, 3, 1.0f)));

		assertThatThrownBy(() -> store.replaceReadyChunks(created.id(), DocumentType.PHONE_DIRECTORY, 1, List.of(
				embeddedChunk(0, "new content", null, 1, 1, 3, 2.0f),
				embeddedChunk(0, "duplicate index", null, 1, 1, 3, 3.0f))))
				.isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);

		assertThat(jdbcTemplate.queryForList("SELECT content FROM document_chunks WHERE document_id = ?",
				String.class, created.id())).containsExactly("old content");
		assertThat(jdbcTemplate.queryForMap("SELECT status, document_type FROM documents WHERE id = ?", created.id()))
				.containsEntry("status", "READY")
				.containsEntry("document_type", "GRADUATION_REQUIREMENTS");
	}

	@Test
	void does_not_replace_chunks_of_document_that_is_not_ready() {
		RegisteredDocument created = store.createProcessing(command("7".repeat(64)));

		assertThatThrownBy(() -> store.replaceReadyChunks(created.id(), DocumentType.GUIDE, 1,
				List.of(embeddedChunk(0, "content", null, 1, 1, 3, 1.0f))))
				.isInstanceOf(com.hanshin.hsu_guide.document.application.DocumentNotReindexableException.class);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM document_chunks WHERE document_id = ?",
				Integer.class, created.id())).isZero();
	}

	private DocumentCreateCommand command(String hash) {
		return new DocumentCreateCommand(
				"컴퓨터공학부 졸업학점",
				"graduation.pdf",
				DocumentType.GRADUATION_REQUIREMENTS,
				"졸업",
				"컴퓨터공학부",
				2026,
				2023,
				2025,
				LocalDate.of(2026, 3, 1),
				null,
				"2026-1",
				"https://www.hs.ac.kr/official.pdf",
				hash);
	}

	private EmbeddedDocumentChunk embeddedChunk(
			int index,
			String content,
			String heading,
			int pageStart,
			int pageEnd,
			int tokenCount,
			float marker) {
		ChunkMetadata metadata = new ChunkMetadata(
				DocumentType.GRADUATION_REQUIREMENTS,
				"졸업",
				"컴퓨터공학부",
				2026,
				2023,
				2025,
				LocalDate.of(2026, 3, 1),
				null,
				"2026-1",
				"https://www.hs.ac.kr/official.pdf");
		DocumentChunkDraft draft = new DocumentChunkDraft(
				content,
				heading,
				pageStart,
				pageEnd,
				index,
				tokenCount,
				metadata,
				"heading-paragraph-v1");
		float[] embedding = new float[1536];
		embedding[0] = marker;
		return new EmbeddedDocumentChunk(draft, embedding);
	}

	private void insertPartialChunk(long documentId) {
		jdbcTemplate.update("""
				INSERT INTO document_chunks (
				    document_id, chunk_index, content, heading,
				    page_start, page_end, token_count, metadata, embedding
				) VALUES (?, 0, 'partial', NULL, 1, 1, 1, '{}'::jsonb, ?::vector)
				""", documentId, zeroVector());
	}

	private String zeroVector() {
		return IntStream.range(0, 1536)
				.mapToObj(index -> "0.0")
				.collect(Collectors.joining(",", "[", "]"));
	}
}
