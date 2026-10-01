package com.hanshin.hsu_guide.common.error;

import com.hanshin.hsu_guide.chat.application.AnswerGenerationUnavailableException;
import com.hanshin.hsu_guide.document.application.DocumentNotReindexableException;
import com.hanshin.hsu_guide.document.application.DuplicateDocumentException;
import com.hanshin.hsu_guide.document.application.DocumentEmbeddingUnavailableException;
import com.hanshin.hsu_guide.document.application.DocumentFailurePersistenceException;
import com.hanshin.hsu_guide.document.application.InvalidPdfException;
import com.hanshin.hsu_guide.document.application.PdfTextUnavailableException;
import com.hanshin.hsu_guide.retrieval.QueryFilterConflictException;
import com.hanshin.hsu_guide.retrieval.QueryEmbeddingUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;

import java.net.URI;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class ApiErrorHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ProblemDetail handleValidation(MethodArgumentNotValidException exception, HttpServletRequest request) {
		Map<String, String> errors = new LinkedHashMap<>();
		exception.getBindingResult().getFieldErrors().forEach(error ->
				errors.putIfAbsent(error.getField(), error.getDefaultMessage()));
		ProblemDetail problem = problem(
				HttpStatus.BAD_REQUEST,
				"VALIDATION_FAILED",
				"요청 값이 올바르지 않습니다.",
				request);
		problem.setProperty("errors", errors);
		return problem;
	}

	@ExceptionHandler(MissingServletRequestPartException.class)
	public ProblemDetail handleMissingPart(MissingServletRequestPartException exception, HttpServletRequest request) {
		return problem(
				HttpStatus.BAD_REQUEST,
				"MISSING_REQUEST_PART",
				"필수 multipart 항목이 없습니다: " + exception.getRequestPartName(),
				request);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ProblemDetail handleUnreadableMessage(HttpMessageNotReadableException exception, HttpServletRequest request) {
		return problem(
				HttpStatus.BAD_REQUEST,
				"MALFORMED_REQUEST",
				"요청 JSON의 형식이나 값이 올바르지 않습니다.",
				request);
	}

	@ExceptionHandler(InvalidPdfException.class)
	public ProblemDetail handleInvalidPdf(InvalidPdfException exception, HttpServletRequest request) {
		return problem(HttpStatus.BAD_REQUEST, "INVALID_PDF", exception.getMessage(), request);
	}

	@ExceptionHandler(QueryFilterConflictException.class)
	public ProblemDetail handleQueryFilterConflict(
			QueryFilterConflictException exception,
			HttpServletRequest request) {
		ProblemDetail problem = problem(
				HttpStatus.BAD_REQUEST,
				"QUERY_FILTER_CONFLICT",
				exception.getMessage(),
				request);
		problem.setProperty("field", exception.field());
		return problem;
	}

	@ExceptionHandler(QueryEmbeddingUnavailableException.class)
	public ProblemDetail handleQueryEmbeddingUnavailable(
			QueryEmbeddingUnavailableException exception,
			HttpServletRequest request) {
		return problem(
				HttpStatus.SERVICE_UNAVAILABLE,
				"EMBEDDING_UNAVAILABLE",
				exception.getMessage(),
				request);
	}

	@ExceptionHandler(AnswerGenerationUnavailableException.class)
	public ProblemDetail handleAnswerGenerationUnavailable(
			AnswerGenerationUnavailableException exception,
			HttpServletRequest request) {
		return problem(
				HttpStatus.SERVICE_UNAVAILABLE,
				"ANSWER_GENERATION_UNAVAILABLE",
				exception.getMessage(),
				request);
	}

	@ExceptionHandler(DuplicateDocumentException.class)
	public ProblemDetail handleDuplicate(DuplicateDocumentException exception, HttpServletRequest request) {
		return problem(HttpStatus.CONFLICT, "DUPLICATE_DOCUMENT", exception.getMessage(), request);
	}

	@ExceptionHandler(DocumentNotReindexableException.class)
	public ProblemDetail handleNotReindexable(DocumentNotReindexableException exception, HttpServletRequest request) {
		return problem(HttpStatus.CONFLICT, "DOCUMENT_NOT_READY", exception.getMessage(), request);
	}

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException exception, HttpServletRequest request) {
		return problem(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER",
				"요청 값이 올바르지 않습니다: " + exception.getName(), request);
	}

	@ExceptionHandler(PdfTextUnavailableException.class)
	public ProblemDetail handlePdfTextUnavailable(
			PdfTextUnavailableException exception,
			HttpServletRequest request) {
		ProblemDetail compensationProblem = compensationProblem(exception, request);
		if (compensationProblem != null) {
			return compensationProblem;
		}
		return problem(
				HttpStatus.UNPROCESSABLE_CONTENT,
				"PDF_TEXT_UNAVAILABLE",
				exception.getMessage(),
				request);
	}

	@ExceptionHandler(DocumentEmbeddingUnavailableException.class)
	public ProblemDetail handleEmbeddingUnavailable(
			DocumentEmbeddingUnavailableException exception,
			HttpServletRequest request) {
		ProblemDetail compensationProblem = compensationProblem(exception, request);
		if (compensationProblem != null) {
			return compensationProblem;
		}
		return problem(
				HttpStatus.SERVICE_UNAVAILABLE,
				"EMBEDDING_UNAVAILABLE",
				exception.getMessage(),
				request);
	}

	@ExceptionHandler(MaxUploadSizeExceededException.class)
	public ProblemDetail handleMaxUploadSize(MaxUploadSizeExceededException exception, HttpServletRequest request) {
		return problem(HttpStatus.CONTENT_TOO_LARGE, "FILE_TOO_LARGE", "업로드 파일 크기 제한을 초과했습니다.", request);
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	public ProblemDetail handleUnsupportedMediaType(
			HttpMediaTypeNotSupportedException exception,
			HttpServletRequest request) {
		return problem(
				HttpStatus.UNSUPPORTED_MEDIA_TYPE,
				"UNSUPPORTED_MEDIA_TYPE",
				"지원하지 않는 요청 part의 content type입니다.",
				request);
	}

	@ExceptionHandler(MultipartException.class)
	public ProblemDetail handleMalformedMultipart(MultipartException exception, HttpServletRequest request) {
		return problem(HttpStatus.BAD_REQUEST, "MALFORMED_MULTIPART", "multipart 요청을 읽을 수 없습니다.", request);
	}

	@ExceptionHandler(DataAccessException.class)
	public ProblemDetail handleDatabaseError(DataAccessException exception, HttpServletRequest request) {
		ProblemDetail compensationProblem = compensationProblem(exception, request);
		if (compensationProblem != null) {
			return compensationProblem;
		}
		log.error(
				"Database operation failed; traceId={}, exception={}, sqlState={}",
				request.getAttribute(RequestTraceFilter.ATTRIBUTE),
				exception.getClass().getSimpleName(),
				sqlState(exception));
		return problem(
				HttpStatus.SERVICE_UNAVAILABLE,
				"DATABASE_UNAVAILABLE",
				"문서 저장소를 일시적으로 사용할 수 없습니다.",
				request);
	}

	@ExceptionHandler(TransactionException.class)
	public ProblemDetail handleDatabaseTransactionError(
			TransactionException exception,
			HttpServletRequest request) {
		ProblemDetail compensationProblem = compensationProblem(exception, request);
		if (compensationProblem != null) {
			return compensationProblem;
		}
		log.error(
				"Database transaction failed; traceId={}, exception={}",
				request.getAttribute(RequestTraceFilter.ATTRIBUTE),
				exception.getClass().getSimpleName());
		return problem(
				HttpStatus.SERVICE_UNAVAILABLE,
				"DATABASE_UNAVAILABLE",
				"문서 저장소를 일시적으로 사용할 수 없습니다.",
				request);
	}

	private String sqlState(Throwable failure) {
		Throwable current = failure;
		while (current != null) {
			if (current instanceof SQLException sqlException) {
				return sqlException.getSQLState();
			}
			current = current.getCause();
		}
		return "unavailable";
	}

	@ExceptionHandler(Exception.class)
	public ProblemDetail handleUnexpectedError(Exception exception, HttpServletRequest request) {
		ProblemDetail compensationProblem = compensationProblem(exception, request);
		if (compensationProblem != null) {
			return compensationProblem;
		}
		if (exception instanceof ErrorResponse errorResponse) {
			HttpStatus status = HttpStatus.resolve(errorResponse.getStatusCode().value());
			if (status != null) {
				return problem(status, status.name(), frameworkErrorMessage(status), request);
			}
		}
		log.error("Unexpected API error; traceId={}", request.getAttribute(RequestTraceFilter.ATTRIBUTE), exception);
		return problem(
				HttpStatus.INTERNAL_SERVER_ERROR,
				"INTERNAL_SERVER_ERROR",
				"요청을 처리하는 중 오류가 발생했습니다.",
				request);
	}

	private String frameworkErrorMessage(HttpStatus status) {
		return switch (status) {
			case NOT_FOUND -> "요청한 API를 찾을 수 없습니다.";
			case METHOD_NOT_ALLOWED -> "지원하지 않는 HTTP method입니다.";
			case NOT_ACCEPTABLE -> "요청한 응답 content type을 제공할 수 없습니다.";
			default -> "요청을 처리할 수 없습니다.";
		};
	}

	private ProblemDetail compensationProblem(Throwable failure, HttpServletRequest request) {
		DocumentFailurePersistenceException compensationFailure = null;
		for (Throwable suppressed : failure.getSuppressed()) {
			if (suppressed instanceof DocumentFailurePersistenceException candidate) {
				compensationFailure = candidate;
				break;
			}
		}
		if (compensationFailure == null) {
			return null;
		}
		Throwable cause = compensationFailure.getCause();
		log.error(
				"Document failure state persistence failed; traceId={}, documentId={}, primary={}, compensation={}",
				request.getAttribute(RequestTraceFilter.ATTRIBUTE),
				compensationFailure.documentId(),
				failure.getClass().getSimpleName(),
				cause == null ? "unavailable" : cause.getClass().getSimpleName());
		return problem(
				HttpStatus.SERVICE_UNAVAILABLE,
				"DATABASE_UNAVAILABLE",
				"문서 저장소를 일시적으로 사용할 수 없습니다.",
				request);
	}

	private ProblemDetail problem(
			HttpStatus status,
			String code,
			String message,
			HttpServletRequest request) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);
		problem.setType(URI.create("https://hsu-guide.local/problems/" + code.toLowerCase().replace('_', '-')));
		problem.setInstance(URI.create(request.getRequestURI()));
		problem.setProperty("timestamp", OffsetDateTime.now());
		problem.setProperty("code", code);
		problem.setProperty("message", message);
		problem.setProperty("path", request.getRequestURI());
		problem.setProperty("traceId", request.getAttribute(RequestTraceFilter.ATTRIBUTE));
		return problem;
	}
}
