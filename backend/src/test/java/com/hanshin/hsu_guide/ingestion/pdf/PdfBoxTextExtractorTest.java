package com.hanshin.hsu_guide.ingestion.pdf;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfBoxTextExtractorTest {

	private final PdfTextExtractor extractor = new PdfBoxTextExtractor();

	@Test
	void extracts_each_page_in_one_based_order() throws IOException {
		byte[] pdf = createTextPdf(List.of("first page", "second page"));

		List<ExtractedPage> pages = extractor.extract(pdf);

		assertThat(pages).extracting(ExtractedPage::pageNumber).containsExactly(1, 2);
		assertThat(pages.get(0).text()).isEqualTo("first page");
		assertThat(pages.get(1).text()).isEqualTo("second page");
	}

	@Test
	void preserves_blank_page_and_one_based_page_numbers() throws IOException {
		byte[] pdf = createTextPdfWithBlankMiddlePage();

		List<ExtractedPage> pages = extractor.extract(pdf);

		assertThat(pages).extracting(ExtractedPage::pageNumber).containsExactly(1, 2, 3);
		assertThat(pages).extracting(ExtractedPage::text)
				.containsExactly("before blank", "", "after blank");
	}

	@Test
	void ignores_text_drawn_outside_the_page_crop_box() throws IOException {
		try (PDDocument document = new PDDocument()) {
			PDPage page = new PDPage();
			document.addPage(page);
			try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
				showText(stream, -300, 700, "facing page left");
				showText(stream, 72, 700, "visible page");
				showText(stream, 700, 650, "facing page right");
				showText(stream, 72, 900, "above page");
			}

			List<ExtractedPage> pages = extractor.extract(save(document));

			assertThat(pages).singleElement().extracting(ExtractedPage::text).isEqualTo("visible page");
		}
	}

	@Test
	void rejects_text_decoded_as_garbled_symbols() throws IOException {
		// Glyph codes decoded without a Unicode mapping come out as Latin-1 symbols like these.
		byte[] pdf = createTextPdf(List.of("ÄÑZ³¾ £ÑÊÆ÷ »Á¥¸ ÐÑÎÍ£¤ ÈÌÊ×Ý ÅÆÇ"));

		assertThatThrownBy(() -> extractor.extract(pdf))
				.isInstanceOf(PdfExtractionException.class)
				.extracting(exception -> ((PdfExtractionException) exception).failure())
				.isEqualTo(PdfExtractionFailure.UNREADABLE_TEXT);
	}

	@Test
	void accepts_readable_text_with_occasional_symbols() throws IOException {
		byte[] pdf = createTextPdf(List.of("Tuition 715,000 won × 2 semesters, 12°C café · résumé"));

		assertThat(extractor.extract(pdf)).singleElement()
				.extracting(ExtractedPage::text)
				.isEqualTo("Tuition 715,000 won × 2 semesters, 12°C café · résumé");
	}

	@Test
	void replaces_control_characters_that_postgres_text_cannot_store() {
		String normalized = PdfBoxTextExtractor.normalize("접수\u0000사이트\u0007 확인\r\n다음\t줄 \n");

		assertThat(normalized).isEqualTo("접수 사이트  확인\n다음\t줄");
		assertThat(normalized).doesNotContain("\u0000");
	}

	@Test
	void rejects_encrypted_pdf() throws IOException {
		byte[] pdf = createEncryptedPdf();

		assertThatThrownBy(() -> extractor.extract(pdf))
				.isInstanceOf(PdfExtractionException.class)
				.extracting(exception -> ((PdfExtractionException) exception).failure())
				.isEqualTo(PdfExtractionFailure.ENCRYPTED);
	}

	@Test
	void rejects_corrupted_pdf() {
		byte[] corrupted = "%PDF-1.7\ntruncated".getBytes();

		assertThatThrownBy(() -> extractor.extract(corrupted))
				.isInstanceOf(PdfExtractionException.class)
				.extracting(exception -> ((PdfExtractionException) exception).failure())
				.isEqualTo(PdfExtractionFailure.CORRUPTED);
	}

	@Test
	void rejects_image_only_pdf() throws IOException {
		byte[] pdf = createImageOnlyPdf();

		assertThatThrownBy(() -> extractor.extract(pdf))
				.isInstanceOf(PdfExtractionException.class)
				.extracting(exception -> ((PdfExtractionException) exception).failure())
				.isEqualTo(PdfExtractionFailure.NO_TEXT);
	}

	@Test
	void rejects_null_and_empty_pdf_bytes_as_corrupted() {
		assertThatThrownBy(() -> extractor.extract(null))
				.isInstanceOf(PdfExtractionException.class)
				.extracting(exception -> ((PdfExtractionException) exception).failure())
				.isEqualTo(PdfExtractionFailure.CORRUPTED);
		assertThatThrownBy(() -> extractor.extract(new byte[0]))
				.isInstanceOf(PdfExtractionException.class)
				.extracting(exception -> ((PdfExtractionException) exception).failure())
				.isEqualTo(PdfExtractionFailure.CORRUPTED);
	}

	private byte[] createTextPdf(List<String> pageTexts) throws IOException {
		try (PDDocument document = new PDDocument()) {
			for (String pageText : pageTexts) {
				addPage(document, pageText);
			}
			return save(document);
		}
	}

	private byte[] createTextPdfWithBlankMiddlePage() throws IOException {
		try (PDDocument document = new PDDocument()) {
			addPage(document, "before blank");
			addPage(document, null);
			addPage(document, "after blank");
			return save(document);
		}
	}

	private byte[] createEncryptedPdf() throws IOException {
		try (PDDocument document = new PDDocument()) {
			addPage(document, "secret");
			StandardProtectionPolicy policy = new StandardProtectionPolicy(
					"owner-password", "user-password", new AccessPermission());
			policy.setEncryptionKeyLength(128);
			document.protect(policy);
			return save(document);
		}
	}

	private byte[] createImageOnlyPdf() throws IOException {
		try (PDDocument document = new PDDocument()) {
			PDPage page = new PDPage();
			document.addPage(page);
			BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
			image.setRGB(0, 0, Color.BLACK.getRGB());
			PDImageXObject pdfImage = LosslessFactory.createFromImage(document, image);
			try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
				stream.drawImage(pdfImage, 72, 720, 10, 10);
			}
			return save(document);
		}
	}

	private void addPage(PDDocument document, String text) throws IOException {
		PDPage page = new PDPage();
		document.addPage(page);
		if (text == null) {
			return;
		}
		try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
			stream.beginText();
			stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
			stream.newLineAtOffset(72, 720);
			stream.showText(text);
			stream.endText();
		}
	}

	private void showText(PDPageContentStream stream, float x, float y, String text) throws IOException {
		stream.beginText();
		stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
		stream.newLineAtOffset(x, y);
		stream.showText(text);
		stream.endText();
	}

	private byte[] save(PDDocument document) throws IOException {
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		document.save(output);
		return output.toByteArray();
	}
}
