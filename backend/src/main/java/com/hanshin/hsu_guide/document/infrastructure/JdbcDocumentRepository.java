package com.hanshin.hsu_guide.document.infrastructure;

import com.hanshin.hsu_guide.document.domain.DocumentCreateCommand;
import com.hanshin.hsu_guide.document.domain.DocumentRepository;
import com.hanshin.hsu_guide.document.domain.DocumentStatus;
import com.hanshin.hsu_guide.document.domain.DocumentSummary;
import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.document.domain.RegisteredDocument;
import com.hanshin.hsu_guide.ingestion.application.DocumentIngestionStore;
import com.hanshin.hsu_guide.ingestion.application.EmbeddedDocumentChunk;
import com.hanshin.hsu_guide.ingestion.chunk.ChunkMetadata;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class JdbcDocumentRepository implements DocumentRepository, DocumentIngestionStore {

	private static final String INSERT_DOCUMENT = """
			INSERT INTO documents (
			    title, original_file_name, document_type, category, department,
			    academic_year, admission_year_from, admission_year_to,
			    effective_from, effective_to, revision, source_url, file_hash, status
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PROCESSING')
			RETURNING id, title, status, page_count, created_at
			""";

	private static final String SELECT_SUMMARIES = """
			SELECT d.id, d.title, d.document_type, d.category, d.department,
			       d.academic_year, d.status, d.source_url, d.created_at,
			       (SELECT count(*) FROM document_chunks dc WHERE dc.document_id = d.id) AS chunk_count
			FROM documents d
			ORDER BY d.created_at DESC, d.id DESC
			""";
	private static final String INSERT_CHUNK = """
			INSERT INTO document_chunks (
			    document_id, chunk_index, content, heading,
			    page_start, page_end, token_count, metadata, embedding
			) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::vector)
			""";

	private final JdbcTemplate jdbcTemplate;
	private final ObjectMapper objectMapper;

	public JdbcDocumentRepository(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
		this.jdbcTemplate = jdbcTemplate;
		this.objectMapper = objectMapper;
	}

	@Override
	public boolean existsByFileHash(String fileHash) {
		Boolean exists = jdbcTemplate.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM documents WHERE file_hash = ?)",
				Boolean.class,
				fileHash);
		return Boolean.TRUE.equals(exists);
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public RegisteredDocument createProcessing(DocumentCreateCommand command) {
		return jdbcTemplate.queryForObject(
				INSERT_DOCUMENT,
				(rs, rowNum) -> new RegisteredDocument(
						rs.getLong("id"),
						rs.getString("title"),
						DocumentStatus.valueOf(rs.getString("status")),
						(Integer) rs.getObject("page_count"),
						0,
						rs.getObject("created_at", java.time.OffsetDateTime.class)),
				command.title(),
				command.originalFileName(),
				command.documentType().name(),
				command.category(),
				command.department(),
				command.academicYear(),
				command.admissionYearFrom(),
				command.admissionYearTo(),
				command.effectiveFrom(),
				command.effectiveTo(),
				command.revision(),
				command.sourceUrl(),
				command.fileHash());
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public RegisteredDocument complete(
			long documentId,
			int pageCount,
			List<EmbeddedDocumentChunk> chunks) {
		if (pageCount < 1 || chunks == null || chunks.isEmpty()) {
			throw new IllegalArgumentException("A completed document needs pages and chunks.");
		}

		jdbcTemplate.batchUpdate(
				INSERT_CHUNK,
				chunks,
				chunks.size(),
				(statement, chunk) -> {
					var draft = chunk.draft();
					statement.setLong(1, documentId);
					statement.setInt(2, draft.chunkIndex());
					statement.setString(3, draft.content());
					statement.setString(4, draft.heading());
					statement.setInt(5, draft.pageStart());
					statement.setInt(6, draft.pageEnd());
					statement.setInt(7, draft.tokenCount());
					statement.setString(8, serializeMetadata(draft.metadata(), draft.algorithmVersion()));
					statement.setString(9, serializeVector(chunk.embedding()));
				});

		int updated = jdbcTemplate.update("""
				UPDATE documents
				SET status = 'READY', page_count = ?, failure_reason = NULL
				WHERE id = ? AND status = 'PROCESSING'
				""", pageCount, documentId);
		if (updated != 1) {
			throw new IllegalStateException("Document is not in PROCESSING state.");
		}

		return jdbcTemplate.queryForObject("""
				SELECT id, title, status, page_count, created_at
				FROM documents
				WHERE id = ?
				""",
				(rs, rowNum) -> new RegisteredDocument(
						rs.getLong("id"),
						rs.getString("title"),
						DocumentStatus.valueOf(rs.getString("status")),
						(Integer) rs.getObject("page_count"),
						chunks.size(),
						rs.getObject("created_at", java.time.OffsetDateTime.class)),
				documentId);
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void fail(long documentId, String failureReason) {
		int updated = jdbcTemplate.update("""
				UPDATE documents
				SET status = 'FAILED', failure_reason = ?, page_count = NULL
				WHERE id = ? AND status = 'PROCESSING'
				""", failureReason, documentId);
		if (updated == 1) {
			jdbcTemplate.update("DELETE FROM document_chunks WHERE document_id = ?", documentId);
		}
	}

	@Override
	public List<DocumentSummary> findAllSummaries() {
		return jdbcTemplate.query(
				SELECT_SUMMARIES,
				(rs, rowNum) -> new DocumentSummary(
						rs.getLong("id"),
						rs.getString("title"),
						DocumentType.valueOf(rs.getString("document_type")),
						rs.getString("category"),
						rs.getString("department"),
						(Integer) rs.getObject("academic_year"),
						DocumentStatus.valueOf(rs.getString("status")),
						rs.getLong("chunk_count"),
						rs.getString("source_url"),
						rs.getObject("created_at", java.time.OffsetDateTime.class)));
	}

	private String serializeMetadata(ChunkMetadata metadata, String algorithmVersion) {
		Map<String, Object> value = new LinkedHashMap<>();
		value.put("documentType", metadata.documentType());
		value.put("category", metadata.category());
		value.put("department", metadata.department());
		value.put("academicYear", metadata.academicYear());
		value.put("admissionYearFrom", metadata.admissionYearFrom());
		value.put("admissionYearTo", metadata.admissionYearTo());
		value.put("effectiveFrom", metadata.effectiveFrom());
		value.put("effectiveTo", metadata.effectiveTo());
		value.put("revision", metadata.revision());
		value.put("sourceUrl", metadata.sourceUrl());
		value.put("algorithmVersion", algorithmVersion);
		try {
			return objectMapper.writeValueAsString(value);
		}
		catch (JacksonException exception) {
			throw new IllegalStateException("Chunk metadata could not be serialized.", exception);
		}
	}

	private String serializeVector(float[] vector) {
		StringBuilder value = new StringBuilder(vector.length * 8).append('[');
		for (int index = 0; index < vector.length; index++) {
			if (index > 0) {
				value.append(',');
			}
			value.append(Float.toString(vector[index]));
		}
		return value.append(']').toString();
	}
}
