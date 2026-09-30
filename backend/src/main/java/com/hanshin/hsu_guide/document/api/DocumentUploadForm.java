package com.hanshin.hsu_guide.document.api;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DocumentUpload", description = "PDF 파일과 JSON metadata로 구성된 multipart 요청")
public record DocumentUploadForm(
		@Schema(type = "string", format = "binary", requiredMode = Schema.RequiredMode.REQUIRED)
		String file,

		@Schema(requiredMode = Schema.RequiredMode.REQUIRED)
		DocumentMetadataRequest metadata) {
}
