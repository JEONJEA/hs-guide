package com.hanshin.hsu_guide.document.api;

import com.hanshin.hsu_guide.document.application.DocumentService;
import com.hanshin.hsu_guide.document.domain.DocumentType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Tag(name = "Documents", description = "공식 학사 PDF 등록 및 목록")
@RestController
@RequestMapping("/api/documents")
public class DocumentController {

	private final DocumentService documentService;

	public DocumentController(DocumentService documentService) {
		this.documentService = documentService;
	}

	@Operation(
			summary = "PDF 문서 등록",
			description = "PDF와 JSON metadata를 검증한 뒤 텍스트 추출, chunking, embedding과 저장을 동기 완료하고 READY 문서를 반환합니다.",
			requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
					required = true,
					content = @Content(
							mediaType = MediaType.MULTIPART_FORM_DATA_VALUE,
							schema = @Schema(implementation = DocumentUploadForm.class))))
	@ApiResponses({
			@ApiResponse(responseCode = "201", description = "등록됨"),
			@ApiResponse(responseCode = "400", description = "metadata 또는 PDF 형식 오류"),
			@ApiResponse(responseCode = "409", description = "동일 파일 중복"),
			@ApiResponse(responseCode = "413", description = "파일 크기 제한 초과"),
			@ApiResponse(responseCode = "422", description = "PDF 텍스트 추출 불가"),
			@ApiResponse(responseCode = "503", description = "embedding 또는 데이터베이스 일시 장애")
	})
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<DocumentRegistrationResponse> register(
			@RequestPart("file") MultipartFile file,
			@Valid @RequestPart("metadata") DocumentMetadataRequest metadata) {
		DocumentRegistrationResponse response = DocumentRegistrationResponse.from(
				documentService.register(file, metadata));
		return ResponseEntity.status(HttpStatus.CREATED).body(response);
	}

	@Operation(summary = "등록 문서 목록", description = "등록된 문서를 최신순으로 반환하며 파일 본문, hash와 embedding은 노출하지 않습니다.")
	@GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
	public List<DocumentSummaryResponse> list() {
		return documentService.list().stream()
				.map(DocumentSummaryResponse::from)
				.toList();
	}

	@Operation(summary = "검색 가능한 문서 재색인", description = "READY 문서의 원본 PDF를 다시 첨부해 현재 chunking 방식으로 검색 조각과 embedding을 다시 만듭니다. "
			+ "documentType을 보내면 문서 유형도 바꿉니다. 새 조각의 embedding이 모두 끝난 뒤 한 transaction에서 기존 조각과 교체하므로, 실패하면 기존 조각이 그대로 검색됩니다.")
	@ApiResponses({
			@ApiResponse(responseCode = "200", description = "재색인됨"),
			@ApiResponse(responseCode = "400", description = "원본과 다른 PDF 또는 잘못된 문서 유형"),
			@ApiResponse(responseCode = "404", description = "문서 없음"),
			@ApiResponse(responseCode = "409", description = "READY가 아닌 문서"),
			@ApiResponse(responseCode = "422", description = "PDF 텍스트 추출 불가"),
			@ApiResponse(responseCode = "503", description = "embedding 또는 데이터베이스 일시 장애")
	})
	@PostMapping(path = "/{id}/reindex", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public DocumentRegistrationResponse reindex(@org.springframework.web.bind.annotation.PathVariable long id,
			@RequestPart("file") MultipartFile file,
			@org.springframework.web.bind.annotation.RequestParam(name = "documentType", required = false) DocumentType documentType) {
		return DocumentRegistrationResponse.from(documentService.reindex(id, file, documentType));
	}

	@Operation(summary = "실패하거나 30분 이상 중단된 문서 재처리", description = "원본 PDF를 다시 첨부합니다. 기존 메타데이터를 사용하며 다른 파일과 정상·진행 중 문서는 거부합니다.")
	@PostMapping(path = "/{id}/retry", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public DocumentRegistrationResponse retry(@org.springframework.web.bind.annotation.PathVariable long id,
			@RequestPart("file") MultipartFile file) {
		return DocumentRegistrationResponse.from(documentService.retry(id, file));
	}
}
