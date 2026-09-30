package com.hanshin.hsu_guide.ingestion.application;

import com.hanshin.hsu_guide.document.domain.DocumentCreateCommand;
import com.hanshin.hsu_guide.document.domain.RegisteredDocument;

import java.util.List;

public interface DocumentIngestionStore {

	RegisteredDocument createProcessing(DocumentCreateCommand command);

	RegisteredDocument complete(long documentId, int pageCount, List<EmbeddedDocumentChunk> chunks);

	void fail(long documentId, String failureReason);
}
