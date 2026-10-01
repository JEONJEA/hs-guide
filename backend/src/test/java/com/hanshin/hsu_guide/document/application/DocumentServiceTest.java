package com.hanshin.hsu_guide.document.application;

import com.hanshin.hsu_guide.document.api.DocumentMetadataRequest;
import com.hanshin.hsu_guide.document.domain.DocumentCreateCommand;
import com.hanshin.hsu_guide.document.domain.DocumentRepository;
import com.hanshin.hsu_guide.document.domain.DocumentStatus;
import com.hanshin.hsu_guide.document.domain.DocumentSummary;
import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.document.domain.RegisteredDocument;
import com.hanshin.hsu_guide.ingestion.application.DocumentIngestionStore;
import com.hanshin.hsu_guide.ingestion.application.EmbeddedDocumentChunk;
import com.hanshin.hsu_guide.ingestion.chunk.ChunkMetadata;
import com.hanshin.hsu_guide.ingestion.chunk.DocumentChunkDraft;
import com.hanshin.hsu_guide.ingestion.chunk.DocumentChunker;
import com.hanshin.hsu_guide.ingestion.embedding.ChunkEmbeddingClient;
import com.hanshin.hsu_guide.ingestion.embedding.EmbeddingFailureException;
import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;
import com.hanshin.hsu_guide.ingestion.pdf.PdfExtractionException;
import com.hanshin.hsu_guide.ingestion.pdf.PdfExtractionFailure;
import com.hanshin.hsu_guide.ingestion.pdf.PdfTextExtractor;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.CannotCreateTransactionException;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class DocumentServiceTest {

	private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-09-30T12:00:00+09:00");

	@Test
	void registers_document_through_extract_chunk_embed_and_complete() {
		List<String> calls = new ArrayList<>();
		byte[] pdfBytes = "%PDF-test".getBytes();
		DocumentCreateCommand[] capturedCommand = new DocumentCreateCommand[1];
		ChunkMetadata[] capturedMetadata = new ChunkMetadata[1];
		List<ExtractedPage> pages = List.of(
				new ExtractedPage(1, "first page"),
				new ExtractedPage(2, "second page"));
		List<DocumentChunkDraft> drafts = List.of(
				draft(0, "first page", 1),
				draft(1, "second page", 2));
		RecordingStore store = new RecordingStore(calls, capturedCommand);
		PdfTextExtractor extractor = bytes -> {
			calls.add("extract");
			assertThat(bytes).containsExactly(pdfBytes);
			return pages;
		};
		DocumentChunker chunker = (actualPages, metadata) -> {
			calls.add("chunk");
			assertThat(actualPages).isEqualTo(pages);
			capturedMetadata[0] = metadata;
			return drafts;
		};
		ChunkEmbeddingClient embeddingClient = contents -> {
			calls.add("embed");
			assertThat(contents).containsExactly("first page", "second page");
			return List.of(vector(1), vector(2));
		};
		DocumentService service = new DocumentService(
				new EmptyDocumentRepository(),
				store,
				new StubPdfFileInspector(new InspectedPdf("guide.pdf", "a".repeat(64), pdfBytes)),
				extractor,
				chunker,
				embeddingClient);

		RegisteredDocument result = service.register(
				new MockMultipartFile("file", "ignored.pdf", "application/pdf", pdfBytes),
				metadata());

		assertThat(calls).containsExactly("createProcessing", "extract", "chunk", "embed", "complete");
		assertThat(result.status()).isEqualTo(DocumentStatus.READY);
		assertThat(result.pageCount()).isEqualTo(2);
		assertThat(result.chunkCount()).isEqualTo(2);
		assertThat(capturedCommand[0].originalFileName()).isEqualTo("guide.pdf");
		assertThat(capturedCommand[0].fileHash()).isEqualTo("a".repeat(64));
		assertThat(capturedMetadata[0]).isEqualTo(new ChunkMetadata(
				DocumentType.GRADUATION_REQUIREMENTS,
				"졸업",
				"컴퓨터공학부",
				2026,
				2023,
				2025,
				LocalDate.of(2026, 3, 1),
				null,
				"2026-1",
				"https://www.hs.ac.kr/official.pdf"));
		assertThat(store.completedChunks).hasSize(2);
		assertThat(store.completedChunks.get(0).draft()).isEqualTo(drafts.get(0));
		assertThat(store.completedChunks.get(0).embedding()[0]).isEqualTo(1.0f);
	}

	@Test
	void marks_failed_when_pdf_has_no_text() {
		Scenario scenario = new Scenario();
		scenario.extractionFailure = new PdfExtractionException(
				PdfExtractionFailure.NO_TEXT,
				"raw extraction detail");

		assertThatThrownBy(() -> scenario.service().register(scenario.file(), metadata()))
				.isInstanceOf(PdfTextUnavailableException.class)
				.hasMessage("PDF에서 검색 가능한 텍스트를 추출할 수 없습니다.");

		assertThat(scenario.calls).containsExactly("createProcessing", "extract", "fail");
		assertThat(scenario.failureReason).isEqualTo("PDF_TEXT_UNAVAILABLE");
	}

	@Test
	void records_unreadable_text_as_distinct_failure_reason() {
		Scenario scenario = new Scenario();
		scenario.extractionFailure = new PdfExtractionException(
				PdfExtractionFailure.UNREADABLE_TEXT,
				"raw extraction detail");

		assertThatThrownBy(() -> scenario.service().register(scenario.file(), metadata()))
				.isInstanceOf(PdfTextUnavailableException.class)
				.hasMessage("PDF에서 검색 가능한 텍스트를 추출할 수 없습니다.");

		assertThat(scenario.calls).containsExactly("createProcessing", "extract", "fail");
		assertThat(scenario.failureReason).isEqualTo("PDF_TEXT_UNREADABLE");
	}

	@Test
	void marks_failed_when_embedding_fails() {
		Scenario scenario = new Scenario();
		scenario.embeddingFailure = new EmbeddingFailureException(
				new IllegalStateException("provider secret"));

		assertThatThrownBy(() -> scenario.service().register(scenario.file(), metadata()))
				.isInstanceOf(DocumentEmbeddingUnavailableException.class)
				.hasMessage("문서 embedding 서비스를 일시적으로 사용할 수 없습니다.");

		assertThat(scenario.calls)
				.containsExactly("createProcessing", "extract", "chunk", "embed", "fail");
		assertThat(scenario.failureReason).isEqualTo("EMBEDDING_UNAVAILABLE");
	}

	@Test
	void marks_failed_when_completion_fails() {
		Scenario scenario = new Scenario();
		scenario.completionFailure = new DataAccessResourceFailureException("database secret");

		assertThatThrownBy(() -> scenario.service().register(scenario.file(), metadata()))
				.isSameAs(scenario.completionFailure);

		assertThat(scenario.calls)
				.containsExactly("createProcessing", "extract", "chunk", "embed", "complete", "fail");
		assertThat(scenario.failureReason).isEqualTo("DATABASE_UNAVAILABLE");
	}

	@Test
	void marks_failed_when_completion_transaction_cannot_start() {
		Scenario scenario = new Scenario();
		scenario.completionFailure = new CannotCreateTransactionException("connection secret");

		assertThatThrownBy(() -> scenario.service().register(scenario.file(), metadata()))
				.isSameAs(scenario.completionFailure);

		assertThat(scenario.calls)
				.containsExactly("createProcessing", "extract", "chunk", "embed", "complete", "fail");
		assertThat(scenario.failureReason).isEqualTo("DATABASE_UNAVAILABLE");
	}

	@Test
	void does_not_mark_failed_when_processing_insert_fails() {
		Scenario scenario = new Scenario();
		scenario.createFailure = new DataAccessResourceFailureException("database unavailable");

		assertThatThrownBy(() -> scenario.service().register(scenario.file(), metadata()))
				.isSameAs(scenario.createFailure);

		assertThat(scenario.calls).containsExactly("createProcessing");
		assertThat(scenario.failureReason).isNull();
	}

	@Test
	void does_not_mark_failed_when_processing_transaction_cannot_start() {
		Scenario scenario = new Scenario();
		scenario.createFailure = new CannotCreateTransactionException("connection secret");

		assertThatThrownBy(() -> scenario.service().register(scenario.file(), metadata()))
				.isSameAs(scenario.createFailure);

		assertThat(scenario.calls).containsExactly("createProcessing");
		assertThat(scenario.failureReason).isNull();
	}

	@Test
	void rejects_duplicate_before_extraction() {
		Scenario scenario = new Scenario();
		scenario.duplicate = true;

		assertThatThrownBy(() -> scenario.service().register(scenario.file(), metadata()))
				.isInstanceOf(DuplicateDocumentException.class);

		assertThat(scenario.calls).containsExactly("createProcessing");
	}

	@Test
	void preserves_original_failure_when_failure_transition_also_fails() {
		Scenario scenario = new Scenario();
		scenario.embeddingFailure = new EmbeddingFailureException();
		scenario.failureTransitionFailure = new DataAccessResourceFailureException("failure transition unavailable");

		DocumentEmbeddingUnavailableException thrown = catchThrowableOfType(
				DocumentEmbeddingUnavailableException.class,
				() -> scenario.service().register(scenario.file(), metadata()));

		assertThat(thrown).isNotNull();
		assertThat(thrown.getSuppressed()).hasSize(1);
		assertThat(thrown.getSuppressed()[0])
				.isInstanceOf(DocumentFailurePersistenceException.class)
				.hasCause(scenario.failureTransitionFailure);
		assertThat(((DocumentFailurePersistenceException) thrown.getSuppressed()[0]).documentId())
				.isEqualTo(7L);
		assertThat(scenario.calls)
				.containsExactly("createProcessing", "extract", "chunk", "embed", "fail");
	}

	private DocumentMetadataRequest metadata() {
		return new DocumentMetadataRequest(
				" 컴퓨터공학부 졸업학점 ",
				DocumentType.GRADUATION_REQUIREMENTS,
				" 졸업 ",
				" 컴퓨터공학부 ",
				2026,
				2023,
				2025,
				LocalDate.of(2026, 3, 1),
				null,
				" 2026-1 ",
				"https://www.hs.ac.kr/official.pdf");
	}

	private DocumentChunkDraft draft(int index, String content, int page) {
		return new DocumentChunkDraft(
				content,
				null,
				page,
				page,
				index,
				2,
				new ChunkMetadata(
						DocumentType.GRADUATION_REQUIREMENTS,
						"졸업",
						"컴퓨터공학부",
						2026,
						2023,
						2025,
						LocalDate.of(2026, 3, 1),
						null,
						"2026-1",
						"https://www.hs.ac.kr/official.pdf"),
				"heading-paragraph-v1");
	}

	private float[] vector(float marker) {
		float[] vector = new float[1536];
		vector[0] = marker;
		return vector;
	}

	private static final class StubPdfFileInspector extends PdfFileInspector {

		private final InspectedPdf result;

		private StubPdfFileInspector(InspectedPdf result) {
			this.result = result;
		}

		@Override
		public InspectedPdf inspect(org.springframework.web.multipart.MultipartFile file) {
			return result;
		}
	}

	private static class EmptyDocumentRepository implements DocumentRepository {

		@Override
		public boolean existsByFileHash(String fileHash) {
			return false;
		}

		@Override
		public List<DocumentSummary> findAllSummaries() {
			return List.of();
		}
	}

	private static final class RecordingStore implements DocumentIngestionStore {

		private final List<String> calls;
		private final DocumentCreateCommand[] capturedCommand;
		private List<EmbeddedDocumentChunk> completedChunks = List.of();

		private RecordingStore(List<String> calls, DocumentCreateCommand[] capturedCommand) {
			this.calls = calls;
			this.capturedCommand = capturedCommand;
		}

		@Override
		public RegisteredDocument createProcessing(DocumentCreateCommand command) {
			calls.add("createProcessing");
			capturedCommand[0] = command;
			return new RegisteredDocument(7L, command.title(), DocumentStatus.PROCESSING, null, 0, CREATED_AT);
		}

		@Override
		public RegisteredDocument complete(
				long documentId,
				long attempt,
				int pageCount,
				List<EmbeddedDocumentChunk> chunks) {
			calls.add("complete");
			completedChunks = List.copyOf(chunks);
			return new RegisteredDocument(7L, "컴퓨터공학부 졸업학점", DocumentStatus.READY, pageCount, chunks.size(), CREATED_AT);
		}

		@Override
		public void fail(long documentId, long attempt, String failureReason) {
			calls.add("fail");
		}

		@Override
		public RegisteredDocument replaceReadyChunks(
				long documentId, DocumentType documentType, int pageCount, List<EmbeddedDocumentChunk> chunks) {
			throw new UnsupportedOperationException();
		}
	}

	private final class Scenario {

		private final List<String> calls = new ArrayList<>();
		private RuntimeException createFailure;
		private RuntimeException extractionFailure;
		private RuntimeException embeddingFailure;
		private RuntimeException completionFailure;
		private RuntimeException failureTransitionFailure;
		private boolean duplicate;
		private String failureReason;

		private MockMultipartFile file() {
			return new MockMultipartFile("file", "guide.pdf", "application/pdf", "%PDF-test".getBytes());
		}

		private DocumentService service() {
			DocumentRepository repository = new EmptyDocumentRepository() {
				@Override
				public boolean existsByFileHash(String fileHash) {
					return duplicate;
				}
			};
			DocumentIngestionStore store = new DocumentIngestionStore() {
				@Override
				public RegisteredDocument createProcessing(DocumentCreateCommand command) {
					calls.add("createProcessing");
					if (duplicate) throw new DuplicateDocumentException();
					if (createFailure != null) {
						throw createFailure;
					}
					return new RegisteredDocument(7L, command.title(), DocumentStatus.PROCESSING, null, 0, CREATED_AT);
				}

				@Override
				public RegisteredDocument complete(long documentId, long attempt, int pageCount, List<EmbeddedDocumentChunk> chunks) {
					calls.add("complete");
					if (completionFailure != null) {
						throw completionFailure;
					}
					return new RegisteredDocument(7L, "title", DocumentStatus.READY, pageCount, chunks.size(), CREATED_AT);
				}

				@Override
				public void fail(long documentId, long attempt, String reason) {
					calls.add("fail");
					failureReason = reason;
					if (failureTransitionFailure != null) {
						throw failureTransitionFailure;
					}
				}

				@Override
				public RegisteredDocument replaceReadyChunks(
						long documentId, DocumentType documentType, int pageCount, List<EmbeddedDocumentChunk> chunks) {
					throw new UnsupportedOperationException();
				}
			};
			PdfTextExtractor extractor = bytes -> {
				calls.add("extract");
				if (extractionFailure != null) {
					throw extractionFailure;
				}
				return List.of(new ExtractedPage(1, "searchable text"));
			};
			DocumentChunker chunker = (pages, metadata) -> {
				calls.add("chunk");
				return List.of(draft(0, "searchable text", 1));
			};
			ChunkEmbeddingClient embeddings = contents -> {
				calls.add("embed");
				if (embeddingFailure != null) {
					throw embeddingFailure;
				}
				return List.of(vector(1));
			};
			return new DocumentService(
					repository,
					store,
					new StubPdfFileInspector(new InspectedPdf("guide.pdf", "a".repeat(64), "%PDF-test".getBytes())),
					extractor,
					chunker,
					embeddings);
		}
	}
}
