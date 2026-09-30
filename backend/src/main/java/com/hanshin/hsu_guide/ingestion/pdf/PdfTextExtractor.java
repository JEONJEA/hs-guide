package com.hanshin.hsu_guide.ingestion.pdf;

import java.util.List;

public interface PdfTextExtractor {

	List<ExtractedPage> extract(byte[] pdfBytes);
}
