package com.hanshin.hsu_guide.ingestion.chunk;

@FunctionalInterface
public interface ChunkTokenCounter {

	int count(String text);
}
