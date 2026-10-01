package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.retrieval.QueryCriteria;

import java.util.List;
import java.util.Optional;

public final class ClarificationPolicy {

	public static final String DEPARTMENT = "department";
	public static final String ADMISSION_YEAR = "admissionYear";

	public Optional<Clarification> clarificationFor(QueryCriteria criteria) {
		return clarificationFor("", criteria);
	}

	public Optional<Clarification> clarificationFor(String question, QueryCriteria criteria) {
		String compact = question.replaceAll("\\s+", "");
		boolean generalGraduation = compact.contains("졸업요건") || compact.contains("졸업조건");
		if (!generalGraduation && !criteria.documentTypes().contains(DocumentType.GRADUATION_REQUIREMENTS)) {
			return Optional.empty();
		}
		boolean missingDepartment = criteria.department() == null;
		boolean missingAdmissionYear = criteria.admissionYear() == null;
		if (missingDepartment && missingAdmissionYear) {
			return Optional.of(new Clarification(
					"정확한 졸업요건을 확인하려면 학과와 입학 연도(학번)를 알려주세요.",
					List.of(DEPARTMENT, ADMISSION_YEAR)));
		}
		if (missingDepartment) {
			return Optional.of(new Clarification(
					"정확한 졸업요건을 확인하려면 학과를 알려주세요.",
					List.of(DEPARTMENT)));
		}
		if (missingAdmissionYear) {
			return Optional.of(new Clarification(
					"정확한 졸업요건을 확인하려면 입학 연도(학번)를 알려주세요.",
					List.of(ADMISSION_YEAR)));
		}
		return Optional.empty();
	}
}
