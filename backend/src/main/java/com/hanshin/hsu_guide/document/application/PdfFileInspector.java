package com.hanshin.hsu_guide.document.application;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;

@Component
public class PdfFileInspector {

	private static final byte[] PDF_SIGNATURE = {'%', 'P', 'D', 'F', '-'};
	private static final int MAX_FILE_NAME_LENGTH = 255;
	private static final long MAX_FILE_SIZE = 20L * 1024 * 1024;

	public InspectedPdf inspect(MultipartFile file) {
		if (file == null || file.isEmpty()) {
			throw new InvalidPdfException("PDF 파일은 비어 있을 수 없습니다.");
		}
		if (file.getSize() > MAX_FILE_SIZE) {
			throw new InvalidPdfException("PDF 파일은 20MB를 넘을 수 없습니다.");
		}

		String fileName = normalizeFileName(file.getOriginalFilename());
		if (!fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
			throw new InvalidPdfException("파일 확장자는 .pdf여야 합니다.");
		}
		if (!"application/pdf".equalsIgnoreCase(file.getContentType())) {
			throw new InvalidPdfException("파일 content type은 application/pdf여야 합니다.");
		}

		try {
			byte[] content = file.getBytes();
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] signature = Arrays.copyOf(content, Math.min(content.length, PDF_SIGNATURE.length));
			if (!MessageDigest.isEqual(signature, PDF_SIGNATURE)) {
				throw new InvalidPdfException("파일 내용이 PDF 시그니처로 시작하지 않습니다.");
			}

			try (PDDocument document = Loader.loadPDF(content)) {
				if (document.isEncrypted()) {
					throw new InvalidPdfException("암호화된 PDF는 등록할 수 없습니다.");
				}
				if (document.getNumberOfPages() < 1) {
					throw new InvalidPdfException("페이지가 없는 PDF는 등록할 수 없습니다.");
				}
			}

			return new InspectedPdf(fileName, HexFormat.of().formatHex(digest.digest(content)), content);
		}
		catch (IOException exception) {
			throw new InvalidPdfException("구조가 올바른 PDF 파일이 아닙니다.", exception);
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", exception);
		}
	}

	private String normalizeFileName(String originalFileName) {
		if (originalFileName == null || originalFileName.isBlank()) {
			throw new InvalidPdfException("원본 파일명이 필요합니다.");
		}
		String normalizedPath = originalFileName.replace('\\', '/');
		String fileName = normalizedPath.substring(normalizedPath.lastIndexOf('/') + 1).trim();
		if (fileName.isBlank() || ".".equals(fileName) || "..".equals(fileName)) {
			throw new InvalidPdfException("원본 파일명이 올바르지 않습니다.");
		}
		if (fileName.length() > MAX_FILE_NAME_LENGTH) {
			throw new InvalidPdfException("원본 파일명은 255자를 넘을 수 없습니다.");
		}
		if (fileName.codePoints().anyMatch(Character::isISOControl)) {
			throw new InvalidPdfException("원본 파일명에 제어문자를 포함할 수 없습니다.");
		}
		return fileName;
	}
}
