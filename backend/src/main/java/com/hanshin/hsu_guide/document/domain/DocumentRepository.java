package com.hanshin.hsu_guide.document.domain;

import java.util.List;

public interface DocumentRepository {

	boolean existsByFileHash(String fileHash);

	default boolean matchesFileHash(long documentId, String fileHash) { return false; }

	List<DocumentSummary> findAllSummaries();
}
