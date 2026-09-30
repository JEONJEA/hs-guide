package com.hanshin.hsu_guide.document.api;

import com.hanshin.hsu_guide.document.api.validation.ValidDocumentMetadata;
import com.hanshin.hsu_guide.document.domain.DocumentType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

@ValidDocumentMetadata
@Schema(name = "DocumentMetadata", description = "등록할 PDF의 적용 범위와 공식 출처")
public record DocumentMetadataRequest(
		@NotBlank
		@Size(max = 255)
		@Schema(example = "2026학년도 학사편람")
		String title,

		@NotNull
		@Schema(example = "ACADEMIC_HANDBOOK")
		DocumentType documentType,

		@NotBlank
		@Size(max = 100)
		@Schema(example = "학사")
		String category,

		@Size(max = 200)
		@Schema(nullable = true, example = "컴퓨터공학부")
		String department,

		@Min(1900)
		@Max(2200)
		@Schema(nullable = true, example = "2026")
		Integer academicYear,

		@Min(1900)
		@Max(2200)
		@Schema(nullable = true, example = "2023")
		Integer admissionYearFrom,

		@Min(1900)
		@Max(2200)
		@Schema(nullable = true, example = "2025")
		Integer admissionYearTo,

		@Schema(nullable = true, example = "2026-03-01")
		LocalDate effectiveFrom,

		@Schema(nullable = true, example = "2027-02-28")
		LocalDate effectiveTo,

		@Size(max = 100)
		@Schema(nullable = true, example = "2026-1")
		String revision,

		@NotBlank
		@Size(max = 2048)
		@Schema(example = "https://www.hs.ac.kr/kor/4950/subview.do")
		String sourceUrl) {
}
