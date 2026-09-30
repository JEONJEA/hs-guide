package com.hanshin.hsu_guide.document.domain;

import java.util.List;

public interface DocumentRepository {

	boolean existsByFileHash(String fileHash);

	List<DocumentSummary> findAllSummaries();
}
