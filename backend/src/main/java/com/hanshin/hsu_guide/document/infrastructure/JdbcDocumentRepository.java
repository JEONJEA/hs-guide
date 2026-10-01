package com.hanshin.hsu_guide.document.infrastructure;

import com.hanshin.hsu_guide.document.domain.DocumentCreateCommand;
import com.hanshin.hsu_guide.document.application.DocumentNotReindexableException;
import com.hanshin.hsu_guide.document.application.DuplicateDocumentException;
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
			ON CONFLICT (file_hash) DO UPDATE SET
			    title = EXCLUDED.title, original_file_name = EXCLUDED.original_file_name,
			    document_type = EXCLUDED.document_type, category = EXCLUDED.category,
			    department = EXCLUDED.department, academic_year = EXCLUDED.academic_year,
			    admission_year_from = EXCLUDED.admission_year_from, admission_year_to = EXCLUDED.admission_year_to,
			    effective_from = EXCLUDED.effective_from, effective_to = EXCLUDED.effective_to,
			    revision = EXCLUDED.revision, source_url = EXCLUDED.source_url,
			    status = 'PROCESSING', failure_reason = NULL, page_count = NULL,
			    processing_attempt = documents.processing_attempt + 1, processing_started_at = CURRENT_TIMESTAMP
			WHERE documents.status = 'FAILED'
			   OR (documents.status = 'PROCESSING' AND documents.processing_started_at < CURRENT_TIMESTAMP - INTERVAL '30 minutes')
			RETURNING id, title, status, page_count, created_at, processing_attempt
			""";

	private static final String SELECT_SUMMARIES = """
			SELECT d.id, d.title, d.document_type, d.category, d.department,
			       d.academic_year, d.status, d.source_url, d.created_at,
			       d.original_file_name, d.admission_year_from, d.admission_year_to, d.effective_from, d.effective_to,
			       d.revision, d.failure_reason,
			       (d.status = 'FAILED' OR (d.status = 'PROCESSING' AND d.processing_started_at < CURRENT_TIMESTAMP - INTERVAL '30 minutes')) AS retryable,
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
		List<RegisteredDocument> claimed = jdbcTemplate.query(
				INSERT_DOCUMENT,
				(rs, rowNum) -> new RegisteredDocument(
						rs.getLong("id"),
						rs.getString("title"),
						DocumentStatus.valueOf(rs.getString("status")),
						(Integer) rs.getObject("page_count"),
						0,
						rs.getObject("created_at", java.time.OffsetDateTime.class),
						rs.getLong("processing_attempt")),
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
		if (claimed.isEmpty()) {
			throw new DuplicateDocumentException();
		}
		RegisteredDocument document = claimed.getFirst();
		jdbcTemplate.update("DELETE FROM document_chunks WHERE document_id = ?", document.id());
		return document;
	}

	@Override
	public boolean matchesFileHash(long documentId, String fileHash) {
		return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
				"SELECT EXISTS (SELECT 1 FROM documents WHERE id = ? AND file_hash = ?)", Boolean.class, documentId, fileHash));
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public RegisteredDocument complete(
			long documentId,
			long attempt,
			int pageCount,
			List<EmbeddedDocumentChunk> chunks) {
		if (pageCount < 1 || chunks == null || chunks.isEmpty()) {
			throw new IllegalArgumentException("A completed document needs pages and chunks.");
		}

		// Hold the row lock until chunks and READY commit, fencing out expired workers and concurrent retries.
		List<Long> owned = jdbcTemplate.queryForList("""
				SELECT id FROM documents WHERE id = ? AND processing_attempt = ? AND status = 'PROCESSING'
				AND processing_started_at >= CURRENT_TIMESTAMP - INTERVAL '30 minutes' FOR UPDATE
				""", Long.class, documentId, attempt);
		if (owned.isEmpty()) {
			throw new IllegalStateException("Document processing attempt has expired or been replaced.");
		}
		insertChunks(documentId, chunks);

		int updated = jdbcTemplate.update("""
				UPDATE documents
				SET status = 'READY', page_count = ?, failure_reason = NULL
				WHERE id = ? AND status = 'PROCESSING'
				""", pageCount, documentId);
		if (updated != 1) {
			throw new IllegalStateException("Document is not in PROCESSING state.");
		}
		return findRegistered(documentId, chunks.size());
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public RegisteredDocument replaceReadyChunks(
			long documentId,
			DocumentType documentType,
			int pageCount,
			List<EmbeddedDocumentChunk> chunks) {
		if (documentType == null || pageCount < 1 || chunks == null || chunks.isEmpty()) {
			throw new IllegalArgumentException("A reindexed document needs a type, pages and chunks.");
		}
		// The row lock serializes concurrent reindexing; retry never claims a READY document.
		List<Long> ready = jdbcTemplate.queryForList(
				"SELECT id FROM documents WHERE id = ? AND status = 'READY' FOR UPDATE", Long.class, documentId);
		if (ready.isEmpty()) {
			throw new DocumentNotReindexableException();
		}
		jdbcTemplate.update("DELETE FROM document_chunks WHERE document_id = ?", documentId);
		insertChunks(documentId, chunks);
		jdbcTemplate.update("UPDATE documents SET document_type = ?, page_count = ? WHERE id = ?",
				documentType.name(), pageCount, documentId);
		return findRegistered(documentId, chunks.size());
	}

	private void insertChunks(long documentId, List<EmbeddedDocumentChunk> chunks) {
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
	}

	private RegisteredDocument findRegistered(long documentId, int chunkCount) {
		return jdbcTemplate.queryForObject("""
				SELECT id, title, status, page_count, created_at, processing_attempt
				FROM documents
				WHERE id = ?
				""",
				(rs, rowNum) -> new RegisteredDocument(
						rs.getLong("id"),
						rs.getString("title"),
						DocumentStatus.valueOf(rs.getString("status")),
						(Integer) rs.getObject("page_count"),
						chunkCount,
						rs.getObject("created_at", java.time.OffsetDateTime.class),
						rs.getLong("processing_attempt")),
				documentId);
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void fail(long documentId, long attempt, String failureReason) {
		int updated = jdbcTemplate.update("""
				UPDATE documents
				SET status = 'FAILED', failure_reason = ?, page_count = NULL
				WHERE id = ? AND status = 'PROCESSING' AND processing_attempt = ?
				""", failureReason, documentId, attempt);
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
						rs.getObject("created_at", java.time.OffsetDateTime.class),
						rs.getString("original_file_name"), rs.getObject("admission_year_from", Integer.class),
						rs.getObject("admission_year_to", Integer.class), rs.getObject("effective_from", java.time.LocalDate.class),
						rs.getObject("effective_to", java.time.LocalDate.class), rs.getString("revision"),
						rs.getString("failure_reason"), rs.getBoolean("retryable")));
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
