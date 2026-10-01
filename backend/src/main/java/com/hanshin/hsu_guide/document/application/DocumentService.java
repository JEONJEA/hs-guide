package com.hanshin.hsu_guide.document.application;

import com.hanshin.hsu_guide.document.api.DocumentMetadataRequest;
import com.hanshin.hsu_guide.document.domain.DocumentCreateCommand;
import com.hanshin.hsu_guide.document.domain.DocumentRepository;
import com.hanshin.hsu_guide.document.domain.DocumentStatus;
import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.document.domain.DocumentSummary;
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
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.TransactionException;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Service
public class DocumentService {

	private final DocumentRepository documentRepository;
	private final DocumentIngestionStore ingestionStore;
	private final PdfFileInspector pdfFileInspector;
	private final PdfTextExtractor pdfTextExtractor;
	private final DocumentChunker documentChunker;
	private final ChunkEmbeddingClient embeddingClient;

	public DocumentService(
			DocumentRepository documentRepository,
			DocumentIngestionStore ingestionStore,
			PdfFileInspector pdfFileInspector,
			PdfTextExtractor pdfTextExtractor,
			DocumentChunker documentChunker,
			ChunkEmbeddingClient embeddingClient) {
		this.documentRepository = documentRepository;
		this.ingestionStore = ingestionStore;
		this.pdfFileInspector = pdfFileInspector;
		this.pdfTextExtractor = pdfTextExtractor;
		this.documentChunker = documentChunker;
		this.embeddingClient = embeddingClient;
	}

	public RegisteredDocument register(MultipartFile file, DocumentMetadataRequest metadata) {
		InspectedPdf inspectedPdf = pdfFileInspector.inspect(file);
		return register(inspectedPdf, metadata);
	}

	public RegisteredDocument retry(long id, MultipartFile file) {
		DocumentSummary saved = find(id);
		InspectedPdf inspected = inspectOriginal(id, file);
		return register(inspected, new DocumentMetadataRequest(saved.title(), saved.documentType(), saved.category(),
				saved.department(), saved.academicYear(), saved.admissionYearFrom(), saved.admissionYearTo(),
				saved.effectiveFrom(), saved.effectiveTo(), saved.revision(), saved.sourceUrl()));
	}

	/**
	 * Rebuilds the chunks of a READY document from its original PDF, for example after a chunking change
	 * or to change its document type. The document stays searchable with its previous chunks while the
	 * new chunks are extracted and embedded, and a failure at any step leaves them in place.
	 *
	 * @param documentType the new document type, or null to keep the saved one
	 */
	public RegisteredDocument reindex(long id, MultipartFile file, DocumentType documentType) {
		DocumentSummary saved = find(id);
		if (saved.status() != DocumentStatus.READY) {
			throw new DocumentNotReindexableException();
		}
		InspectedPdf inspected = inspectOriginal(id, file);
		DocumentType type = documentType == null ? saved.documentType() : documentType;
		ChunkMetadata chunkMetadata = new ChunkMetadata(type, saved.category(), saved.department(),
				saved.academicYear(), saved.admissionYearFrom(), saved.admissionYearTo(), saved.effectiveFrom(),
				saved.effectiveTo(), saved.revision(), saved.sourceUrl());
		try {
			PreparedChunks prepared = prepareChunks(inspected.content(), chunkMetadata);
			return ingestionStore.replaceReadyChunks(id, type, prepared.pageCount(), prepared.chunks());
		}
		catch (RuntimeException exception) {
			throw mapProcessingFailure(exception);
		}
	}

	private DocumentSummary find(long id) {
		return documentRepository.findAllSummaries().stream().filter(document -> document.id() == id)
				.findFirst().orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND));
	}

	private InspectedPdf inspectOriginal(long id, MultipartFile file) {
		InspectedPdf inspected = pdfFileInspector.inspect(file);
		if (!documentRepository.matchesFileHash(id, inspected.sha256())) {
			throw new InvalidPdfException("처음 등록했던 것과 동일한 내용의 PDF가 아닙니다. 같은 PDF를 선택해 주세요.");
		}
		return inspected;
	}

	private RegisteredDocument register(InspectedPdf inspectedPdf, DocumentMetadataRequest metadata) {

		DocumentCreateCommand command = new DocumentCreateCommand(
				metadata.title().trim(),
				inspectedPdf.originalFileName(),
				metadata.documentType(),
				metadata.category().trim(),
				nullIfBlank(metadata.department()),
				metadata.academicYear(),
				metadata.admissionYearFrom(),
				metadata.admissionYearTo(),
				metadata.effectiveFrom(),
				metadata.effectiveTo(),
				nullIfBlank(metadata.revision()),
				metadata.sourceUrl().trim(),
				inspectedPdf.sha256());

		RegisteredDocument processing;
		try {
			processing = ingestionStore.createProcessing(command);
		}
		catch (DuplicateKeyException exception) {
			if (hasFileHashConstraint(exception)) {
				throw new DuplicateDocumentException();
			}
			throw exception;
		}

		try {
			ChunkMetadata chunkMetadata = new ChunkMetadata(
					metadata.documentType(),
					metadata.category().trim(),
					nullIfBlank(metadata.department()),
					metadata.academicYear(),
					metadata.admissionYearFrom(),
					metadata.admissionYearTo(),
					metadata.effectiveFrom(),
					metadata.effectiveTo(),
					nullIfBlank(metadata.revision()),
					metadata.sourceUrl().trim());
			PreparedChunks prepared = prepareChunks(inspectedPdf.content(), chunkMetadata);
			return ingestionStore.complete(
					processing.id(), processing.processingAttempt(), prepared.pageCount(), prepared.chunks());
		}
		catch (RuntimeException exception) {
			RuntimeException mapped = mapProcessingFailure(exception);
			try {
				ingestionStore.fail(processing.id(), processing.processingAttempt(), failureReason(mapped));
			}
			catch (RuntimeException compensationFailure) {
				mapped.addSuppressed(new DocumentFailurePersistenceException(
						processing.id(),
						compensationFailure));
			}
			throw mapped;
		}
	}

	private PreparedChunks prepareChunks(byte[] content, ChunkMetadata chunkMetadata) {
		List<ExtractedPage> pages = pdfTextExtractor.extract(content);
		List<DocumentChunkDraft> drafts = documentChunker.chunk(pages, chunkMetadata);
		if (drafts.isEmpty()) {
			throw new PdfTextUnavailableException();
		}
		List<float[]> embeddings = embeddingClient.embed(
				drafts.stream().map(DocumentChunkDraft::content).toList());
		List<EmbeddedDocumentChunk> embeddedChunks = new java.util.ArrayList<>(drafts.size());
		for (int index = 0; index < drafts.size(); index++) {
			embeddedChunks.add(new EmbeddedDocumentChunk(drafts.get(index), embeddings.get(index)));
		}
		return new PreparedChunks(pages.size(), embeddedChunks);
	}

	private record PreparedChunks(int pageCount, List<EmbeddedDocumentChunk> chunks) {
	}

	@Transactional(readOnly = true)
	public List<DocumentSummary> list() {
		return documentRepository.findAllSummaries();
	}

	private String nullIfBlank(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

	private boolean hasFileHashConstraint(Throwable exception) {
		Throwable current = exception;
		while (current != null) {
			if (current.getMessage() != null
					&& current.getMessage().contains("documents_file_hash_unique")) {
				return true;
			}
			current = current.getCause();
		}
		return false;
	}

	private RuntimeException mapProcessingFailure(RuntimeException exception) {
		if (exception instanceof PdfTextUnavailableException
				|| exception instanceof DocumentEmbeddingUnavailableException) {
			return exception;
		}
		if (exception instanceof PdfExtractionException) {
			return new PdfTextUnavailableException(exception);
		}
		if (exception instanceof EmbeddingFailureException) {
			return new DocumentEmbeddingUnavailableException(exception);
		}
		return exception;
	}

	private String failureReason(RuntimeException exception) {
		if (exception instanceof PdfTextUnavailableException) {
			return exception.getCause() instanceof PdfExtractionException extraction
					&& extraction.failure() == PdfExtractionFailure.UNREADABLE_TEXT
					? "PDF_TEXT_UNREADABLE"
					: "PDF_TEXT_UNAVAILABLE";
		}
		if (exception instanceof DocumentEmbeddingUnavailableException) {
			return "EMBEDDING_UNAVAILABLE";
		}
		if (exception instanceof DataAccessException || exception instanceof TransactionException) {
			return "DATABASE_UNAVAILABLE";
		}
		return "INGESTION_FAILED";
	}
}
