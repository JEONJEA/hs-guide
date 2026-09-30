package com.hanshin.hsu_guide.document.api.validation;

import com.hanshin.hsu_guide.document.api.DocumentMetadataRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.net.URI;

public class DocumentMetadataValidator implements ConstraintValidator<ValidDocumentMetadata, DocumentMetadataRequest> {

	@Override
	public boolean isValid(DocumentMetadataRequest value, ConstraintValidatorContext context) {
		if (value == null) {
			return true;
		}

		boolean valid = true;
		context.disableDefaultConstraintViolation();

		if (value.admissionYearFrom() != null
				&& value.admissionYearTo() != null
				&& value.admissionYearTo() < value.admissionYearFrom()) {
			addViolation(context, "admissionYearTo", "적용 입학년도 종료값은 시작값 이상이어야 합니다.");
			valid = false;
		}

		if (value.effectiveFrom() != null
				&& value.effectiveTo() != null
				&& value.effectiveTo().isBefore(value.effectiveFrom())) {
			addViolation(context, "effectiveTo", "시행 종료일은 시작일 이후여야 합니다.");
			valid = false;
		}

		if (value.sourceUrl() != null && !value.sourceUrl().isBlank() && !isHttpUrl(value.sourceUrl().trim())) {
			addViolation(context, "sourceUrl", "공식 원본 URL은 유효한 http 또는 https URL이어야 합니다.");
			valid = false;
		}

		valid &= hasNoControlCharacters(context, "title", value.title());
		valid &= hasNoControlCharacters(context, "category", value.category());
		valid &= hasNoControlCharacters(context, "department", value.department());
		valid &= hasNoControlCharacters(context, "revision", value.revision());

		return valid;
	}

	private boolean hasNoControlCharacters(
			ConstraintValidatorContext context,
			String field,
			String value) {
		if (value == null || value.codePoints().noneMatch(Character::isISOControl)) {
			return true;
		}
		addViolation(context, field, "제어문자를 포함할 수 없습니다.");
		return false;
	}

	private boolean isHttpUrl(String value) {
		try {
			URI uri = URI.create(value);
			return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
					&& uri.getHost() != null;
		}
		catch (IllegalArgumentException exception) {
			return false;
		}
	}

	private void addViolation(ConstraintValidatorContext context, String field, String message) {
		context.buildConstraintViolationWithTemplate(message)
				.addPropertyNode(field)
				.addConstraintViolation();
	}
}
