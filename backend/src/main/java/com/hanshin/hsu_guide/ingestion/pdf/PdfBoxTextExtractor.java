package com.hanshin.hsu_guide.ingestion.pdf;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class PdfBoxTextExtractor implements PdfTextExtractor {

	@Override
	public List<ExtractedPage> extract(byte[] pdfBytes) {
		if (pdfBytes == null || pdfBytes.length == 0) {
			throw new PdfExtractionException(
					PdfExtractionFailure.CORRUPTED,
					"PDF 데이터가 비어 있습니다.");
		}
		try (PDDocument document = Loader.loadPDF(pdfBytes)) {
			if (document.isEncrypted()) {
				throw new PdfExtractionException(
						PdfExtractionFailure.ENCRYPTED,
						"암호화된 PDF에서는 텍스트를 추출할 수 없습니다.");
			}
			if (document.getNumberOfPages() == 0) {
				throw new PdfExtractionException(
						PdfExtractionFailure.CORRUPTED,
						"PDF에 페이지가 없습니다.");
			}
			PDFTextStripper stripper = new PDFTextStripper();
			List<ExtractedPage> pages = new ArrayList<>(document.getNumberOfPages());
			for (int pageNumber = 1; pageNumber <= document.getNumberOfPages(); pageNumber++) {
				stripper.setStartPage(pageNumber);
				stripper.setEndPage(pageNumber);
				pages.add(new ExtractedPage(pageNumber, normalize(stripper.getText(document))));
			}
			if (pages.stream().map(ExtractedPage::text).noneMatch(this::containsLetterOrDigit)) {
				throw new PdfExtractionException(
						PdfExtractionFailure.NO_TEXT,
						"PDF에서 문자 또는 숫자 텍스트를 찾을 수 없습니다.");
			}
			return List.copyOf(pages);
		}
		catch (InvalidPasswordException exception) {
			throw new PdfExtractionException(
					PdfExtractionFailure.ENCRYPTED,
					"암호화된 PDF에서는 텍스트를 추출할 수 없습니다.",
					exception);
		}
		catch (PdfExtractionException exception) {
			throw exception;
		}
		catch (IOException | RuntimeException exception) {
			throw new PdfExtractionException(
					PdfExtractionFailure.CORRUPTED,
					"PDF 텍스트를 추출할 수 없습니다.",
					exception);
		}
	}

	private boolean containsLetterOrDigit(String text) {
		return text.codePoints().anyMatch(Character::isLetterOrDigit);
	}

	private String normalize(String text) {
		String lineNormalized = text
				.replace("\r\n", "\n")
				.replace('\r', '\n')
				.replace('\u00a0', ' ');
		return Arrays.stream(lineNormalized.split("\n", -1))
				.map(String::stripTrailing)
				.collect(Collectors.joining("\n"))
				.strip();
	}
}
