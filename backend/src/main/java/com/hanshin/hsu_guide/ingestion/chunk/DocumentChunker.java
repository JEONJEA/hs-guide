package com.hanshin.hsu_guide.ingestion.chunk;

import com.hanshin.hsu_guide.ingestion.pdf.ExtractedPage;

import java.util.List;

public interface DocumentChunker {

	List<DocumentChunkDraft> chunk(List<ExtractedPage> pages, ChunkMetadata metadata);
}
