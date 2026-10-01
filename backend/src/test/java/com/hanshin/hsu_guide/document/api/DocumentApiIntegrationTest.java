package com.hanshin.hsu_guide.document.api;

import com.hanshin.hsu_guide.PostgresIntegrationTestSupport;
import com.hanshin.hsu_guide.ingestion.embedding.ChunkEmbeddingClient;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import com.hanshin.hsu_guide.ingestion.embedding.EmbeddingFailureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.io.ByteArrayOutputStream;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(DocumentApiIntegrationTest.EmbeddingTestConfiguration.class)
class DocumentApiIntegrationTest extends PostgresIntegrationTestSupport {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TestChunkEmbeddingClient embeddingClient;

	@BeforeEach
	void cleanDatabase() {
		jdbcTemplate.update("DELETE FROM documents");
		embeddingClient.reset();
	}

	@Test
	void registersPdfAsReadyStoresChunksAndListsIt() throws Exception {
		mockMvc.perform(multipart("/api/documents")
				.file(pdf("handbook.pdf", "first"))
				.file(metadata(validMetadata("첫 번째 문서"))))
				.andExpect(status().isCreated())
				.andExpect(header().exists("X-Trace-Id"))
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.title").value("첫 번째 문서"))
				.andExpect(jsonPath("$.status").value("READY"))
				.andExpect(jsonPath("$.pageCount").value(2))
				.andExpect(jsonPath("$.chunkCount").value(greaterThan(0)));

		assertThat(jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM document_chunks dc
				JOIN documents d ON d.id = dc.document_id
				WHERE d.title = '첫 번째 문서'
				  AND dc.page_start = 1
				  AND dc.page_end = 2
				  AND dc.metadata ->> 'documentType' = 'ACADEMIC_HANDBOOK'
				  AND dc.metadata ->> 'algorithmVersion' = 'heading-paragraph-v4'
				  AND vector_dims(dc.embedding) = 1536
				""", Integer.class)).isPositive();

		mockMvc.perform(multipart("/api/documents")
				.file(pdf("guide.pdf", "second"))
				.file(metadata(validMetadata("두 번째 문서"))))
				.andExpect(status().isCreated());

		mockMvc.perform(get("/api/documents"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].title").value("두 번째 문서"))
				.andExpect(jsonPath("$[0].documentType").value("ACADEMIC_HANDBOOK"))
				.andExpect(jsonPath("$[0].status").value("READY"))
				.andExpect(jsonPath("$[0].chunkCount").value(greaterThan(0)))
				.andExpect(jsonPath("$[0].fileHash").doesNotExist())
				.andExpect(jsonPath("$[0].originalFileName").value("guide.pdf"))
				.andExpect(jsonPath("$[0].retryable").value(false))
				.andExpect(jsonPath("$[1].title").value("첫 번째 문서"));
	}

	@Test
	void rejectsInvalidMetadataWithProblemDetails() throws Exception {
		String invalidMetadata = """
				{
				  "title": " ",
				  "documentType": "ACADEMIC_HANDBOOK",
				  "category": "학사",
				  "admissionYearFrom": 2026,
				  "admissionYearTo": 2025,
				  "effectiveFrom": "2026-03-01",
				  "effectiveTo": "2026-02-01",
				  "sourceUrl": "not-a-url"
				}
				""";

		mockMvc.perform(multipart("/api/documents")
				.file(pdf("handbook.pdf", "invalid-metadata"))
				.file(metadata(invalidMetadata)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.message").isNotEmpty())
				.andExpect(jsonPath("$.path").value("/api/documents"))
				.andExpect(jsonPath("$.traceId").isNotEmpty())
				.andExpect(jsonPath("$.errors.title").isNotEmpty())
				.andExpect(jsonPath("$.errors.admissionYearTo").isNotEmpty())
				.andExpect(jsonPath("$.errors.effectiveTo").isNotEmpty())
				.andExpect(jsonPath("$.errors.sourceUrl").isNotEmpty());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM documents", Integer.class)).isZero();
	}

	@Test
	void rejectsFileWhoseContentIsNotPdf() throws Exception {
		MockMultipartFile fakePdf = new MockMultipartFile(
				"file",
				"fake.pdf",
				MediaType.APPLICATION_PDF_VALUE,
				"plain text".getBytes(StandardCharsets.UTF_8));

		mockMvc.perform(multipart("/api/documents")
				.file(fakePdf)
				.file(metadata(validMetadata("가짜 PDF"))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PDF"));
	}

	@Test
	void rejectsForgedPdfHeader() throws Exception {
		MockMultipartFile forgedPdf = new MockMultipartFile(
				"file",
				"forged.pdf",
				MediaType.APPLICATION_PDF_VALUE,
				"%PDF-1.7\nnot a structurally valid PDF".getBytes(StandardCharsets.UTF_8));

		mockMvc.perform(multipart("/api/documents")
				.file(forgedPdf)
				.file(metadata(validMetadata("위조 PDF"))))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_PDF"));
	}

	@Test
	void rejectsControlCharactersInMetadataWithBadRequest() throws Exception {
		String metadataWithNullCharacter = validMetadata("유효\\u0000하지 않은 제목");

		mockMvc.perform(multipart("/api/documents")
				.file(pdf("handbook.pdf", "control-character"))
				.file(metadata(metadataWithNullCharacter)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors.title").isNotEmpty());

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM documents", Integer.class)).isZero();
	}

	@Test
	void returnsProblemDetailsForUnsupportedMetadataPartType() throws Exception {
		MockMultipartFile textMetadata = new MockMultipartFile(
				"metadata",
				"metadata.txt",
				MediaType.TEXT_PLAIN_VALUE,
				validMetadata("잘못된 metadata media type").getBytes(StandardCharsets.UTF_8));

		mockMvc.perform(multipart("/api/documents")
				.file(pdf("handbook.pdf", "unsupported-metadata-type"))
				.file(textMetadata))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"))
				.andExpect(jsonPath("$.traceId").isNotEmpty());
	}

	@Test
	void rejects_duplicate_hash_after_first_document_is_ready() throws Exception {
		MockMultipartFile firstFile = pdf("first-name.pdf", "same-content");
		MockMultipartFile secondFile = new MockMultipartFile(
				"file",
				"second-name.pdf",
				MediaType.APPLICATION_PDF_VALUE,
				firstFile.getBytes());

		mockMvc.perform(multipart("/api/documents")
				.file(firstFile)
				.file(metadata(validMetadata("원본 문서"))))
				.andExpect(status().isCreated());

		mockMvc.perform(multipart("/api/documents")
				.file(secondFile)
				.file(metadata(validMetadata("이름만 다른 문서"))))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.status").value(409))
				.andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM documents", Integer.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM documents", String.class)).isEqualTo("READY");
	}

	@Test
	void returns_unprocessable_entity_and_failed_status_for_image_only_pdf() throws Exception {
		mockMvc.perform(multipart("/api/documents")
				.file(imageOnlyPdf("scan.pdf"))
				.file(metadata(validMetadata("스캔 문서"))))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("PDF_TEXT_UNAVAILABLE"))
				.andExpect(jsonPath("$.detail").value("PDF에서 검색 가능한 텍스트를 추출할 수 없습니다."));

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM documents", String.class)).isEqualTo("FAILED");
		assertThat(jdbcTemplate.queryForObject("SELECT failure_reason FROM documents", String.class))
				.isEqualTo("PDF_TEXT_UNAVAILABLE");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM document_chunks", Integer.class)).isZero();
	}

	@Test
	void returns_service_unavailable_and_failed_status_when_embedding_fails() throws Exception {
		embeddingClient.failWith(new EmbeddingFailureException(
				new IllegalStateException("provider response must stay private")));

		mockMvc.perform(multipart("/api/documents")
				.file(pdf("embedding-failure.pdf", "embedding failure"))
				.file(metadata(validMetadata("Embedding 실패 문서"))))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("EMBEDDING_UNAVAILABLE"))
				.andExpect(jsonPath("$.detail").value("문서 embedding 서비스를 일시적으로 사용할 수 없습니다."))
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.not(
						org.hamcrest.Matchers.containsString("provider response"))));

		assertThat(jdbcTemplate.queryForObject("SELECT status FROM documents", String.class)).isEqualTo("FAILED");
		assertThat(jdbcTemplate.queryForObject("SELECT failure_reason FROM documents", String.class))
				.isEqualTo("EMBEDDING_UNAVAILABLE");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM document_chunks", Integer.class)).isZero();
	}

	@Test
	void publishesMultipartContractInOpenApi() throws Exception {
		mockMvc.perform(get("/swagger-ui.html"))
				.andExpect(status().is3xxRedirection());

		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.paths['/api/documents'].post.requestBody.required").value(true))
				.andExpect(jsonPath("$.paths['/api/documents'].post.requestBody.content['multipart/form-data']").exists())
				.andExpect(jsonPath("$.components.schemas.DocumentUpload.properties.file.type").value("string"))
				.andExpect(jsonPath("$.components.schemas.DocumentUpload.properties.file.format").value("binary"))
				.andExpect(jsonPath("$.components.schemas.DocumentUpload.properties.metadata").exists())
				.andExpect(jsonPath("$.paths['/api/documents'].post.responses['422']").exists())
				.andExpect(jsonPath("$.paths['/api/documents'].post.responses['503']").exists())
				.andExpect(jsonPath("$.paths['/api/documents'].post.description")
						.value(org.hamcrest.Matchers.containsString("READY")));
	}

	@Test
	void retriesFailedDocumentUsingSameFileAndPreservesMetadata() throws Exception {
		var original = pdf("retry.pdf", "retry fixture");
		embeddingClient.failWith(new EmbeddingFailureException());
		mockMvc.perform(multipart("/api/documents").file(original).file(metadata(validMetadata("재처리 원본"))))
				.andExpect(status().isServiceUnavailable());
		long id = jdbcTemplate.queryForObject("SELECT id FROM documents", Long.class);
		mockMvc.perform(get("/api/documents"))
				.andExpect(jsonPath("$[0].retryable").value(true))
				.andExpect(jsonPath("$[0].failureReason").value("EMBEDDING_UNAVAILABLE"));
		mockMvc.perform(multipart("/api/documents/{id}/retry", id).file(pdf("other.pdf", "wrong fixture")))
				.andExpect(status().isBadRequest());
		embeddingClient.reset();
		mockMvc.perform(multipart("/api/documents/{id}/retry", id).file(original))
				.andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.title").value("재처리 원본"))
				.andExpect(jsonPath("$.status").value("READY"));
		mockMvc.perform(multipart("/api/documents/{id}/retry", id).file(original))
				.andExpect(status().isConflict());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM documents", Integer.class)).isEqualTo(1);
	}

	private MockMultipartFile pdf(String fileName, String uniqueContent) throws Exception {
		byte[] pdfBytes;
		try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			addTextPage(document, uniqueContent + " page one");
			addTextPage(document, uniqueContent + " page two");
			document.save(output);
			pdfBytes = output.toByteArray();
		}
		return new MockMultipartFile(
				"file",
				fileName,
				MediaType.APPLICATION_PDF_VALUE,
				pdfBytes);
	}

	private void addTextPage(PDDocument document, String text) throws Exception {
		PDPage page = new PDPage();
		document.addPage(page);
		try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
			stream.beginText();
			stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
			stream.newLineAtOffset(72, 720);
			stream.showText(text);
			stream.endText();
		}
	}

	private MockMultipartFile imageOnlyPdf(String fileName) throws Exception {
		byte[] pdfBytes;
		try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
			PDPage page = new PDPage();
			document.addPage(page);
			BufferedImage image = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
			image.setRGB(0, 0, Color.BLACK.getRGB());
			PDImageXObject pdfImage = LosslessFactory.createFromImage(document, image);
			try (PDPageContentStream stream = new PDPageContentStream(document, page)) {
				stream.drawImage(pdfImage, 72, 720, 10, 10);
			}
			document.save(output);
			pdfBytes = output.toByteArray();
		}
		return new MockMultipartFile("file", fileName, MediaType.APPLICATION_PDF_VALUE, pdfBytes);
	}

	private MockMultipartFile metadata(String json) {
		return new MockMultipartFile(
				"metadata",
				"metadata.json",
				MediaType.APPLICATION_JSON_VALUE,
				json.getBytes(StandardCharsets.UTF_8));
	}

	private String validMetadata(String title) {
		return """
				{
				  "title": "%s",
				  "documentType": "ACADEMIC_HANDBOOK",
				  "category": "학사",
				  "department": null,
				  "academicYear": 2026,
				  "admissionYearFrom": null,
				  "admissionYearTo": null,
				  "effectiveFrom": "2026-03-01",
				  "effectiveTo": null,
				  "revision": null,
				  "sourceUrl": "https://www.hs.ac.kr/kor/4950/subview.do"
				}
				""".formatted(title);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class EmbeddingTestConfiguration {

		@Bean
		@Primary
		TestChunkEmbeddingClient testChunkEmbeddingClient() {
			return new TestChunkEmbeddingClient();
		}
	}

	static final class TestChunkEmbeddingClient implements ChunkEmbeddingClient {

		private RuntimeException failure;
		private final List<List<String>> calls = new ArrayList<>();

		@Override
		public List<float[]> embed(List<String> contents) {
			calls.add(List.copyOf(contents));
			if (failure != null) {
				throw failure;
			}
			List<float[]> result = new ArrayList<>();
			for (int index = 0; index < contents.size(); index++) {
				float[] vector = new float[1536];
				vector[0] = index + 1;
				result.add(vector);
			}
			return List.copyOf(result);
		}

		void failWith(RuntimeException exception) {
			failure = exception;
		}

		void reset() {
			failure = null;
			calls.clear();
		}
	}
}
