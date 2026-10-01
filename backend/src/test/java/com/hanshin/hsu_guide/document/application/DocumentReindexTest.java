package com.hanshin.hsu_guide.document.application;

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
import com.hanshin.hsu_guide.ingestion.embedding.EmbeddingFailureException;
import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentReindexTest {

	private static final OffsetDateTime CREATED_AT = OffsetDateTime.parse("2026-10-01T12:00:00+09:00");

	private final List<String> calls = new ArrayList<>();
	private DocumentStatus status = DocumentStatus.READY;
	private boolean sameFile = true;
	private RuntimeException embeddingFailure;
	private ChunkMetadata chunkedWith;
	private DocumentType replacedWith;

	@Test
	void embeds_new_chunks_before_swapping_them_in_with_the_new_type() {
		RegisteredDocument result = service().reindex(50L, file(), DocumentType.PHONE_DIRECTORY);

		assertThat(calls).containsExactly("extract", "chunk", "embed", "replace");
		assertThat(chunkedWith.documentType()).isEqualTo(DocumentType.PHONE_DIRECTORY);
		assertThat(chunkedWith.category()).isEqualTo("전화번호");
		assertThat(chunkedWith.sourceUrl()).isEqualTo("https://www.hs.ac.kr/kor/4986/subview.do");
		assertThat(replacedWith).isEqualTo(DocumentType.PHONE_DIRECTORY);
		assertThat(result.status()).isEqualTo(DocumentStatus.READY);
	}

	@Test
	void keeps_the_saved_type_when_none_is_given() {
		service().reindex(50L, file(), null);

		assertThat(replacedWith).isEqualTo(DocumentType.GUIDE);
	}

	@Test
	void embedding_failure_leaves_the_ready_document_untouched() {
		embeddingFailure = new EmbeddingFailureException();

		assertThatThrownBy(() -> service().reindex(50L, file(), DocumentType.PHONE_DIRECTORY))
				.isInstanceOf(DocumentEmbeddingUnavailableException.class);
		assertThat(calls).containsExactly("extract", "chunk", "embed");
	}

	@Test
	void rejects_documents_that_are_not_ready_and_different_files() {
		status = DocumentStatus.FAILED;
		assertThatThrownBy(() -> service().reindex(50L, file(), null))
				.isInstanceOf(DocumentNotReindexableException.class);

		status = DocumentStatus.READY;
		sameFile = false;
		assertThatThrownBy(() -> service().reindex(50L, file(), null))
				.isInstanceOf(InvalidPdfException.class);
		assertThat(calls).isEmpty();
	}

	private DocumentService service() {
		DocumentRepository repository = new DocumentRepository() {
			@Override
			public boolean existsByFileHash(String fileHash) {
				return true;
			}

			@Override
			public boolean matchesFileHash(long documentId, String fileHash) {
				return sameFile;
			}

			@Override
			public List<DocumentSummary> findAllSummaries() {
				return List.of(new DocumentSummary(50L, "교내 전화번호", DocumentType.GUIDE, "전화번호", null, null,
						status, 32, "https://www.hs.ac.kr/kor/4986/subview.do", CREATED_AT));
			}
		};
		DocumentIngestionStore store = new DocumentIngestionStore() {
			@Override
			public RegisteredDocument createProcessing(DocumentCreateCommand command) {
				throw new AssertionError("reindex must not reset the document to PROCESSING");
			}

			@Override
			public RegisteredDocument complete(long id, long attempt, int pageCount, List<EmbeddedDocumentChunk> chunks) {
				throw new AssertionError("reindex completes through replaceReadyChunks");
			}

			@Override
			public void fail(long id, long attempt, String reason) {
				throw new AssertionError("reindex must not mark a READY document FAILED");
			}

			@Override
			public RegisteredDocument replaceReadyChunks(
					long id, DocumentType documentType, int pageCount, List<EmbeddedDocumentChunk> chunks) {
				calls.add("replace");
				replacedWith = documentType;
				return new RegisteredDocument(id, "교내 전화번호", DocumentStatus.READY, pageCount, chunks.size(), CREATED_AT);
			}
		};
		PdfFileInspector inspector = new PdfFileInspector() {
			@Override
			public InspectedPdf inspect(MultipartFile file) {
				return new InspectedPdf("교내 전화번호.pdf", "c".repeat(64), "%PDF-test".getBytes());
			}
		};
		return new DocumentService(repository, store, inspector,
				bytes -> {
					calls.add("extract");
					return List.of(new ExtractedPage(1, "소속 업무명 전화번호 실번호"));
				},
				(pages, metadata) -> {
					calls.add("chunk");
					chunkedWith = metadata;
					return List.of(new DocumentChunkDraft("소속: 인권센터", "인권센터 > 인권센터_담당", 1, 1, 0, 5,
							metadata, "phone-directory-row-v1"));
				},
				contents -> {
					calls.add("embed");
					if (embeddingFailure != null) throw embeddingFailure;
					return List.of(new float[1536]);
				});
	}

	private MockMultipartFile file() {
		return new MockMultipartFile("file", "교내 전화번호.pdf", "application/pdf", "%PDF-test".getBytes());
	}
}
