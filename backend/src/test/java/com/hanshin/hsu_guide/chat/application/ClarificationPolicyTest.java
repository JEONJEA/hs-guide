package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import com.hanshin.hsu_guide.retrieval.QueryCriteria;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ClarificationPolicyTest {

	private final ClarificationPolicy policy = new ClarificationPolicy();

	@Test
	void asksForDepartmentAndAdmissionYearForUnscopedGraduationQuestion() {
		QueryCriteria criteria = new QueryCriteria(
				null, null, null, List.of(DocumentType.GRADUATION_REQUIREMENTS), null);

		assertThat(policy.clarificationFor(criteria)).hasValueSatisfying(clarification -> {
			assertThat(clarification.message()).isEqualTo("정확한 졸업요건을 확인하려면 학과와 입학 연도(학번)를 알려주세요.");
			assertThat(clarification.missingFields()).containsExactly("department", "admissionYear");
		});
	}

	@Test
	void namesOnlyTheMissingField() {
		QueryCriteria missingYear = new QueryCriteria(
				"컴퓨터공학부", null, null, List.of(DocumentType.GRADUATION_REQUIREMENTS), null);
		QueryCriteria missingDepartment = new QueryCriteria(
				null, 2021, null, List.of(DocumentType.GRADUATION_REQUIREMENTS), null);

		assertThat(policy.clarificationFor(missingYear)).map(Clarification::missingFields)
				.contains(List.of("admissionYear"));
		assertThat(policy.clarificationFor(missingDepartment)).map(Clarification::missingFields)
				.contains(List.of("department"));
	}

	@Test
	void allowsGraduationQuestionWhenRequiredCriteriaArePresent() {
		QueryCriteria criteria = new QueryCriteria(
				"컴퓨터공학부", 2021, null, List.of(DocumentType.GRADUATION_REQUIREMENTS), null);

		assertThat(policy.clarificationFor(criteria)).isEmpty();
	}

	@Test
	void doesNotRequireGraduationCriteriaForGeneralAcademicQuestion() {
		QueryCriteria criteria = new QueryCriteria(
				null, null, null, List.of(DocumentType.ACADEMIC_GUIDE), null);

		assertThat(policy.clarificationFor(criteria)).isEmpty();
	}
}
