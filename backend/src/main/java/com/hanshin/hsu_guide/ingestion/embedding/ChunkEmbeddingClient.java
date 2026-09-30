package com.hanshin.hsu_guide.ingestion.embedding;

import java.util.List;

public interface ChunkEmbeddingClient {

	List<float[]> embed(List<String> contents);
}
