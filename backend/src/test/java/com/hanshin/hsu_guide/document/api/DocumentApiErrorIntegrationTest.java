package com.hanshin.hsu_guide.document.api;

import com.hanshin.hsu_guide.common.error.ApiErrorHandler;
import com.hanshin.hsu_guide.common.error.RequestTraceFilter;
import com.hanshin.hsu_guide.document.application.DocumentEmbeddingUnavailableException;
import com.hanshin.hsu_guide.document.application.DocumentFailurePersistenceException;
import com.hanshin.hsu_guide.document.application.PdfTextUnavailableException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentApiErrorIntegrationTest.ThrowingController.class)
@Import({ApiErrorHandler.class, RequestTraceFilter.class, DocumentApiErrorIntegrationTest.ThrowingController.class})
@ExtendWith(OutputCaptureExtension.class)
class DocumentApiErrorIntegrationTest {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void mapsDatabaseFailureToServiceUnavailableProblemDetails() throws Exception {
		mockMvc.perform(get("/test-errors/database"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"))
				.andExpect(jsonPath("$.message").value("문서 저장소를 일시적으로 사용할 수 없습니다."))
				.andExpect(jsonPath("$.detail").value("문서 저장소를 일시적으로 사용할 수 없습니다."))
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("database details"))))
				.andExpect(jsonPath("$.traceId").isNotEmpty());
	}

	@Test
	void doesNotLogDatabaseExceptionDetails(CapturedOutput output) throws Exception {
		mockMvc.perform(get("/test-errors/database-sensitive"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"));

		assertThat(output.getAll())
				.doesNotContain("SECRET_PDF_TEXT_MARKER")
				.doesNotContain("SECRET_VECTOR_MARKER");
	}

	@Test
	void mapsTransactionStartFailureToSanitizedServiceUnavailable(CapturedOutput output) throws Exception {
		mockMvc.perform(get("/test-errors/transaction-start"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"))
				.andExpect(jsonPath("$.detail").value("문서 저장소를 일시적으로 사용할 수 없습니다."));

		assertThat(output.getAll()).doesNotContain("transaction connection secret");
	}

	@Test
	void mapsUnexpectedFailureToSanitizedInternalServerError() throws Exception {
		mockMvc.perform(get("/test-errors/unexpected"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.code").value("INTERNAL_SERVER_ERROR"))
				.andExpect(jsonPath("$.detail").value("요청을 처리하는 중 오류가 발생했습니다."))
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("internal secret"))))
				.andExpect(jsonPath("$.traceId").isNotEmpty());
	}

	@Test
	void mapsPdfTextFailureToUnprocessableProblemDetails() throws Exception {
		mockMvc.perform(get("/test-errors/pdf-text"))
				.andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.code").value("PDF_TEXT_UNAVAILABLE"))
				.andExpect(jsonPath("$.detail").value("PDF에서 검색 가능한 텍스트를 추출할 수 없습니다."))
				.andExpect(jsonPath("$.traceId").isNotEmpty());
	}

	@Test
	void mapsEmbeddingFailureToServiceUnavailableProblemDetails() throws Exception {
		mockMvc.perform(get("/test-errors/embedding"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("EMBEDDING_UNAVAILABLE"))
				.andExpect(jsonPath("$.detail").value("문서 embedding 서비스를 일시적으로 사용할 수 없습니다."))
				.andExpect(jsonPath("$.traceId").isNotEmpty());
	}

	@Test
	void mapsPdfFailureWithFailedCompensationToDatabaseUnavailable(
			CapturedOutput output) throws Exception {
		mockMvc.perform(get("/test-errors/pdf-compensation"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"))
				.andExpect(jsonPath("$.detail").value("문서 저장소를 일시적으로 사용할 수 없습니다."));

		assertThat(output.getAll())
				.contains("documentId=71")
				.doesNotContain("pdf compensation database secret");
	}

	@Test
	void mapsEmbeddingFailureWithFailedCompensationToDatabaseUnavailable(
			CapturedOutput output) throws Exception {
		mockMvc.perform(get("/test-errors/embedding-compensation"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("DATABASE_UNAVAILABLE"))
				.andExpect(jsonPath("$.detail").value("문서 저장소를 일시적으로 사용할 수 없습니다."));

		assertThat(output.getAll())
				.contains("documentId=72")
				.doesNotContain("embedding compensation database secret");
	}

	@Test
	void preservesNotFoundStatusInProblemDetails() throws Exception {
		mockMvc.perform(get("/api/not-found"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"))
				.andExpect(jsonPath("$.traceId").isNotEmpty());
	}

	@Test
	void preservesMethodNotAllowedStatusInProblemDetails() throws Exception {
		mockMvc.perform(post("/test-errors/database"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"))
				.andExpect(jsonPath("$.traceId").isNotEmpty());
	}

	@RestController
	public static class ThrowingController {

		@GetMapping("/test-errors/database")
		void databaseError() {
			throw new DataAccessResourceFailureException("database details");
		}

		@GetMapping("/test-errors/database-sensitive")
		void sensitiveDatabaseError() {
			throw new DataAccessResourceFailureException(
					"batch failed with SECRET_PDF_TEXT_MARKER and SECRET_VECTOR_MARKER");
		}

		@GetMapping("/test-errors/transaction-start")
		void transactionStartError() {
			throw new CannotCreateTransactionException("transaction connection secret");
		}

		@GetMapping("/test-errors/unexpected")
		void unexpectedError() {
			throw new IllegalStateException("internal secret");
		}

		@GetMapping("/test-errors/pdf-text")
		void pdfTextError() {
			throw new PdfTextUnavailableException();
		}

		@GetMapping("/test-errors/embedding")
		void embeddingError() {
			throw new DocumentEmbeddingUnavailableException(
					new IllegalStateException("provider secret"));
		}

		@GetMapping("/test-errors/pdf-compensation")
		void pdfCompensationError() {
			PdfTextUnavailableException exception = new PdfTextUnavailableException();
			exception.addSuppressed(new DocumentFailurePersistenceException(
					71L,
					new DataAccessResourceFailureException("pdf compensation database secret")));
			throw exception;
		}

		@GetMapping("/test-errors/embedding-compensation")
		void embeddingCompensationError() {
			DocumentEmbeddingUnavailableException exception = new DocumentEmbeddingUnavailableException(
					new IllegalStateException("provider secret"));
			exception.addSuppressed(new DocumentFailurePersistenceException(
					72L,
					new DataAccessResourceFailureException("embedding compensation database secret")));
			throw exception;
		}
	}
}
