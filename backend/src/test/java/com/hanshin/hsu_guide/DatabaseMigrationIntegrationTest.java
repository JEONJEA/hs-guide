package com.hanshin.hsu_guide;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class DatabaseMigrationIntegrationTest extends PostgresIntegrationTestSupport {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@AfterEach
	void cleanDatabase() {
		jdbcTemplate.update("DELETE FROM documents");
	}

	@Test
	void appliesMigrationsAndCreatesPgvectorSchema() {
		String extensionVersion = jdbcTemplate.queryForObject(
				"SELECT extversion FROM pg_extension WHERE extname = 'vector'",
				String.class);
		String embeddingType = jdbcTemplate.queryForObject("""
				SELECT format_type(attribute.atttypid, attribute.atttypmod)
				FROM pg_attribute attribute
				JOIN pg_class table_definition ON table_definition.oid = attribute.attrelid
				JOIN pg_namespace schema_definition ON schema_definition.oid = table_definition.relnamespace
				WHERE schema_definition.nspname = current_schema()
				  AND table_definition.relname = 'document_chunks'
				  AND attribute.attname = 'embedding'
				""", String.class);
		Integer successfulMigrations = jdbcTemplate.queryForObject(
				"SELECT count(*) FROM flyway_schema_history WHERE success",
				Integer.class);

		assertThat(extensionVersion).isNotBlank();
		assertThat(embeddingType).isEqualTo("vector(1536)");
		assertThat(successfulMigrations).isEqualTo(9);
		assertThat(tableExists("documents")).isTrue();
		assertThat(tableExists("document_chunks")).isTrue();
		assertThat(tableExists("official_links")).isTrue();
	}

	@Test
	void storesVectorsAndOrdersByCosineDistance() {
		Long documentId = jdbcTemplate.queryForObject("""
				INSERT INTO documents (
				    title, original_file_name, document_type, category,
				    source_url, file_hash, status, page_count
				) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
				RETURNING id
				""",
				Long.class,
				"Vector integration test",
				"vector-test.pdf",
				"TEST",
				"test",
				"https://www.hs.ac.kr/",
				"0".repeat(64),
				"PROCESSING",
				1);

		insertChunk(documentId, 0, "nearest", vector(1.0, 0.0));
		insertChunk(documentId, 1, "middle", vector(0.8, 0.2));
		insertChunk(documentId, 2, "farthest", vector(0.0, 1.0));

		List<String> orderedContents = jdbcTemplate.queryForList("""
				SELECT content
				FROM document_chunks
				WHERE document_id = ?
				ORDER BY embedding <=> ?::vector, chunk_index
				""",
				String.class,
				documentId,
				vector(1.0, 0.0));

		assertThat(orderedContents).containsExactly("nearest", "middle", "farthest");
	}

	@Test
	void phoneDirectoryUrlCleanupChangesOnlyTheTrackedUrlAndKeepsEmbeddings() throws java.io.IOException {
		String tracked = "https://www.hs.ac.kr/kor/4986/subview.do?utm_source=chatgpt.com";
		String other = "https://www.hs.ac.kr/kor/4929/subview.do?utm_source=chatgpt.com";
		Long target = insertDocument("교내 전화번호", tracked, "1".repeat(64));
		Long untouched = insertDocument("휴학 안내", other, "2".repeat(64));
		insertChunk(target, 0, "소속: 인권센터", vector(1.0, 0.0), "{\"sourceUrl\":\"" + tracked + "\",\"category\":\"전화번호\"}");
		insertChunk(untouched, 0, "휴학", vector(0.0, 1.0), "{\"sourceUrl\":\"" + other + "\"}");
		String embeddingBefore = jdbcTemplate.queryForObject(
				"SELECT embedding::text FROM document_chunks WHERE document_id = ?", String.class, target);

		String migration = new String(new org.springframework.core.io.ClassPathResource(
				"db/migration/V7__clean_phone_directory_source_url.sql").getInputStream().readAllBytes(),
				java.nio.charset.StandardCharsets.UTF_8);
		for (String statement : migration.replaceAll("(?m)^--.*$", "").split(";")) {
			if (!statement.isBlank()) jdbcTemplate.update(statement);
		}

		String clean = "https://www.hs.ac.kr/kor/4986/subview.do";
		assertThat(jdbcTemplate.queryForObject("SELECT source_url FROM documents WHERE id = ?", String.class, target))
				.isEqualTo(clean);
		assertThat(jdbcTemplate.queryForMap(
				"SELECT metadata ->> 'sourceUrl' AS url, metadata ->> 'category' AS category, embedding::text AS embedding"
						+ " FROM document_chunks WHERE document_id = ?", target))
				.containsEntry("url", clean).containsEntry("category", "전화번호").containsEntry("embedding", embeddingBefore);
		assertThat(jdbcTemplate.queryForObject("SELECT source_url FROM documents WHERE id = ?", String.class, untouched))
				.isEqualTo(other);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT metadata ->> 'sourceUrl' FROM document_chunks WHERE document_id = ?", String.class, untouched))
				.isEqualTo(other);
	}

	private Long insertDocument(String title, String sourceUrl, String hash) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO documents (title, original_file_name, document_type, category, source_url, file_hash, status, page_count)
				VALUES (?, ?, 'GUIDE', 'test', ?, ?, 'READY', 1)
				RETURNING id
				""", Long.class, title, title + ".pdf", sourceUrl, hash);
	}

	private boolean tableExists(String tableName) {
		Boolean exists = jdbcTemplate.queryForObject(
				"SELECT to_regclass(current_schema() || '.' || ?) IS NOT NULL",
				Boolean.class,
				tableName);
		return Boolean.TRUE.equals(exists);
	}

	private void insertChunk(Long documentId, int chunkIndex, String content, String embedding) {
		insertChunk(documentId, chunkIndex, content, embedding, "{\"category\":\"test\"}");
	}

	private void insertChunk(Long documentId, int chunkIndex, String content, String embedding, String metadata) {
		jdbcTemplate.update("""
				INSERT INTO document_chunks (
				    document_id, chunk_index, content, heading,
				    page_start, page_end, token_count, metadata, embedding
				) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::vector)
				""",
				documentId,
				chunkIndex,
				content,
				"Test heading",
				1,
				1,
				1,
				metadata,
				embedding);
	}

	private String vector(double first, double second) {
		return IntStream.range(0, 1536)
				.mapToObj(index -> {
					if (index == 0) {
						return Double.toString(first);
					}
					if (index == 1) {
						return Double.toString(second);
					}
					return "0.0";
				})
				.collect(Collectors.joining(",", "[", "]"));
	}
}
