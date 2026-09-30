package com.hanshin.hsu_guide.ingestion.pdf;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class PdfBoxTextExtractor implements PdfTextExtractor {

	/**
	 * Share of garbled characters (non-whitespace control characters, Latin-1 symbols, private-use and
	 * replacement characters) above which a document is unreadable. A PDF whose fonts lacked a Unicode
	 * mapping measured 0.61; the registered readable documents measured at most 0.003.
	 */
	static final double MAX_GARBLED_RATIO = 0.2;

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
			PDFTextStripper stripper = new PageBoundedTextStripper();
			List<String> rawTexts = new ArrayList<>(document.getNumberOfPages());
			List<ExtractedPage> pages = new ArrayList<>(document.getNumberOfPages());
			for (int pageNumber = 1; pageNumber <= document.getNumberOfPages(); pageNumber++) {
				stripper.setStartPage(pageNumber);
				stripper.setEndPage(pageNumber);
				String rawText = stripper.getText(document);
				rawTexts.add(rawText);
				pages.add(new ExtractedPage(pageNumber, normalize(rawText)));
			}
			if (pages.stream().map(ExtractedPage::text).noneMatch(this::containsLetterOrDigit)) {
				throw new PdfExtractionException(
						PdfExtractionFailure.NO_TEXT,
						"PDF에서 문자 또는 숫자 텍스트를 찾을 수 없습니다.");
			}
			// Measured before normalization, which removes the control characters garbled text is full of.
			if (garbledRatio(rawTexts) > MAX_GARBLED_RATIO) {
				throw new PdfExtractionException(
						PdfExtractionFailure.UNREADABLE_TEXT,
						"PDF 텍스트가 읽을 수 없는 문자로 추출됩니다. 글꼴에 유니코드 매핑이 없는 PDF일 수 있습니다.");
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

	/** Share of garbled characters among all non-whitespace characters of the document. */
	private double garbledRatio(List<String> texts) {
		long visible = 0;
		long garbled = 0;
		for (String text : texts) {
			for (int index = 0; index < text.length(); index++) {
				char character = text.charAt(index);
				if (Character.isWhitespace(character)) {
					continue;
				}
				visible++;
				if (isGarbled(character)) {
					garbled++;
				}
			}
		}
		return visible == 0 ? 0.0 : (double) garbled / visible;
	}

	private boolean isGarbled(char character) {
		boolean control = Character.isISOControl(character);
		// Latin-1 symbols appear when glyph codes are decoded without a Unicode mapping; the middle dot
		// is excluded because Korean text uses it ("신·편입생").
		boolean latin1 = character >= '\u0080' && character <= 'ÿ' && character != '·';
		boolean privateUse = character >= '' && character <= '';
		return control || latin1 || privateUse || character == '�';
	}

	/**
	 * Unifies line breaks and replaces other control characters with spaces. Symbol-font bullets can be
	 * extracted as NUL, which PostgreSQL text columns reject.
	 */
	static String normalize(String text) {
		String lineNormalized = text
				.replace("\r\n", "\n")
				.replace('\r', '\n')
				.replace('\u00a0', ' ')
				.replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ");
		return Arrays.stream(lineNormalized.split("\n", -1))
				.map(String::stripTrailing)
				.collect(Collectors.joining("\n"))
				.strip();
	}

	/**
	 * Drops glyphs whose center lies outside the page's crop box. Spread-based layouts (for example
	 * the 2026 guidebook) draw the facing page's text off-page, and PDFTextStripper would otherwise
	 * attribute that text to the wrong page number.
	 */
	private static final class PageBoundedTextStripper extends PDFTextStripper {

		@Override
		protected void processTextPosition(TextPosition text) {
			PDRectangle cropBox = getCurrentPage().getCropBox();
			boolean rotated = getCurrentPage().getRotation() % 180 != 0;
			float pageWidth = rotated ? cropBox.getHeight() : cropBox.getWidth();
			float pageHeight = rotated ? cropBox.getWidth() : cropBox.getHeight();
			float centerX = text.getX() + text.getWidth() / 2;
			float centerY = text.getY() - text.getHeight() / 2;
			if (centerX < 0 || centerX > pageWidth || centerY < 0 || centerY > pageHeight) {
				return;
			}
			super.processTextPosition(text);
		}
	}
}
