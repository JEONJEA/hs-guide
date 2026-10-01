package com.hanshin.hsu_guide.ingestion.application;

import com.hanshin.hsu_guide.document.domain.DocumentCreateCommand;
import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.document.domain.RegisteredDocument;

import java.util.List;

public interface DocumentIngestionStore {

	RegisteredDocument createProcessing(DocumentCreateCommand command);

	RegisteredDocument complete(long documentId, long attempt, int pageCount, List<EmbeddedDocumentChunk> chunks);

	void fail(long documentId, long attempt, String failureReason);

	/**
	 * Replaces the chunks of a READY document in one transaction, so searches see either the previous
	 * or the new chunks. Throws {@code DocumentNotReindexableException} when the document is not READY.
	 */
	RegisteredDocument replaceReadyChunks(
			long documentId, DocumentType documentType, int pageCount, List<EmbeddedDocumentChunk> chunks);
}
