package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.document.domain.DocumentType;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class QueryFilterResolverTest {

	private final QueryFilterResolver resolver = new QueryFilterResolver(new DepartmentDictionary(List.of(
			"컴퓨터공학부",
			"사회복지학",
			"IT영상콘텐츠학과",
			"경제학",
			"국제경제학")));

	@Test
	void recognizes_calendar_years_without_turning_an_admission_year_into_a_calendar_year() {
		assertThat(resolver.resolve("2026년 2학기 성적조회 언제야", QueryFilters.empty()).academicYear())
				.isEqualTo(2026);
		assertThat(resolver.resolve("27년도 기말시험 일정", QueryFilters.empty()).academicYear()).isEqualTo(2027);
		for (String question : List.of("2023년 입학 성적조회 언제야", "2023년도 입학 성적조회 언제야")) {
			var criteria = resolver.resolve(question, QueryFilters.empty());
			assertThat(criteria.admissionYear()).isEqualTo(2023);
			assertThat(criteria.academicYear()).isNull();
		}
	}

	@Test
	void extractsDepartmentAdmissionYearAcademicYearAndDocumentType() {
		QueryCriteria criteria = resolver.resolve(
				"2023학번 컴퓨터 공학부 학생의 2026학년도 졸업학점을 알려줘",
				QueryFilters.empty());

		assertThat(criteria.department()).isEqualTo("컴퓨터공학부");
		assertThat(criteria.admissionYear()).isEqualTo(2023);
		assertThat(criteria.academicYear()).isEqualTo(2026);
		assertThat(criteria.documentTypes()).containsExactly(DocumentType.GRADUATION_REQUIREMENTS);
		assertThat(criteria.referenceDate()).isNull();
	}

	@Test
	void keepsExplicitReferenceDateAndUsesQuestionWhenExplicitValueIsAbsent() {
		QueryFilters filters = new QueryFilters(
				null,
				2023,
				null,
				List.of(DocumentType.GRADUATION_REQUIREMENTS),
				LocalDate.of(2026, 3, 1));

		QueryCriteria criteria = resolver.resolve("2023학번 컴퓨터공학부 졸업학점", filters);

		assertThat(criteria.department()).isEqualTo("컴퓨터공학부");
		assertThat(criteria.admissionYear()).isEqualTo(2023);
		assertThat(criteria.referenceDate()).isEqualTo(LocalDate.of(2026, 3, 1));
	}

	@Test
	void rejectsConflictBetweenExplicitFilterAndQuestion() {
		QueryFilters filters = new QueryFilters(null, 2022, null, List.of(), null);

		assertThatThrownBy(() -> resolver.resolve("2023학번 졸업학점", filters))
				.isInstanceOf(QueryFilterConflictException.class)
				.hasMessageContaining("admissionYear");
	}

	@Test
	void rejectsAmbiguousDepartmentsAndYearsInQuestion() {
		assertThatThrownBy(() -> resolver.resolve(
				"컴퓨터공학부와 사회복지학 중 2022학번과 2023학번의 차이는?",
				QueryFilters.empty()))
				.isInstanceOf(QueryFilterConflictException.class);
	}

	@Test
	void rejectsDocumentTypeConflict() {
		QueryFilters filters = new QueryFilters(
				null,
				null,
				null,
				List.of(DocumentType.SCHOLARSHIP_GUIDE),
				null);

		assertThatThrownBy(() -> resolver.resolve("졸업학점을 알려줘", filters))
				.isInstanceOf(QueryFilterConflictException.class)
				.hasMessageContaining("documentTypes");
	}

	@Test
	void recognizesGraduationCreditQuestionsWithoutTheWordGraduationRequirements() {
		for (String question : List.of(
				"23학번 소프트웨어 졸업하려면 이수학점이 몇이야",
				"졸업 학점 알려줘",
				"졸업하려면 몇 학점 들어야 돼?",
				"복수전공하면 전공학점 몇 학점이야?")) {
			assertThat(resolver.resolve(question, QueryFilters.empty()).documentTypes())
					.as(question)
					.containsExactly(DocumentType.GRADUATION_REQUIREMENTS);
		}
		for (String question : List.of(
				"졸업예정증명서는 언제부터 발급돼?",
				"졸업논문은 언제 이수해?",
				"부전공 이수학점은 몇 학점이야?",
				"수강신청 최대 학점은?", "졸업요건 알려줘", "졸업조건 알려줘",
				"부전공학점은 몇 학점 필요해?", "2026학번 사회복지학 졸업요건에 다전공이 필수야?")) {
			assertThat(resolver.resolve(question, QueryFilters.empty()).documentTypes())
					.as(question)
					.isEmpty();
		}
	}

	@Test
	void doesNotTurnTopicKeywordsOtherThanGraduationIntoDocumentTypeFilters() {
		for (String question : List.of(
				"리스타트장학금은 누가 받을 수 있어?",
				"복수전공은 언제부터 신청할 수 있어?",
				"다전공 의무화가 뭐야?",
				"휴학 관련 규정 알려줘",
				"학칙에 따른 교육과정 이수 기준은?")) {
			assertThat(resolver.resolve(question, QueryFilters.empty()).documentTypes())
					.as(question)
					.isEmpty();
		}
	}

	@Test
	void keepsExplicitDocumentTypeFilterWithoutQuestionKeyword() {
		QueryFilters filters = new QueryFilters(null, null, null, List.of(DocumentType.SCHOLARSHIP_GUIDE), null);

		QueryCriteria criteria = resolver.resolve("리스타트장학금은 누가 받을 수 있어?", filters);

		assertThat(criteria.documentTypes()).containsExactly(DocumentType.SCHOLARSHIP_GUIDE);
	}

	@Test
	void expandsTwoDigitAdmissionAndAcademicYears() {
		QueryFilterResolver withAliases = new QueryFilterResolver(new DepartmentDictionary(
				List.of("컴퓨터공학부"), Map.of("컴퓨터공학부", List.of("컴공"))));

		QueryCriteria abbreviated = withAliases.resolve("21학번 컴공 졸업학점 뭐야?", QueryFilters.empty());
		assertThat(abbreviated.department()).isEqualTo("컴퓨터공학부");
		assertThat(abbreviated.admissionYear()).isEqualTo(2021);
		assertThat(abbreviated.documentTypes()).containsExactly(DocumentType.GRADUATION_REQUIREMENTS);

		assertThat(resolver.resolve("20년도 입학생 졸업학점", QueryFilters.empty()).admissionYear()).isEqualTo(2020);
		assertThat(resolver.resolve("19년에 입학했어요", QueryFilters.empty()).admissionYear()).isEqualTo(2019);
		assertThat(resolver.resolve("99학번도 되나요", QueryFilters.empty()).admissionYear()).isEqualTo(1999);
		assertThat(resolver.resolve("26학년도 학사일정", QueryFilters.empty()).academicYear()).isEqualTo(2026);
	}

	@Test
	void ignoresTwoDigitNumbersThatAreNotYears() {
		QueryCriteria criteria = resolver.resolve("12학점 미만이면 장학금 못 받아? 3월 입학식은 언제야?", QueryFilters.empty());

		assertThat(criteria.admissionYear()).isNull();
		assertThat(criteria.academicYear()).isNull();
		assertThat(resolver.resolve("2021학번 졸업학점", QueryFilters.empty()).admissionYear()).isEqualTo(2021);
	}

	@Test
	void treatsAliasAndCanonicalNameAsTheSameDepartmentInConflictCheck() {
		QueryFilterResolver withAliases = new QueryFilterResolver(new DepartmentDictionary(
				List.of("컴퓨터공학부"), Map.of("컴퓨터공학부", List.of("컴공"))));
		QueryFilters filters = new QueryFilters("컴공", 2021, null, List.of(), null);

		QueryCriteria criteria = withAliases.resolve("컴퓨터공학부 21학번 졸업학점", filters);

		assertThat(criteria.department()).isEqualTo("컴퓨터공학부");
		assertThat(criteria.admissionYear()).isEqualTo(2021);
	}

	@Test
	void rejectsTwoDigitYearThatConflictsWithExplicitFilter() {
		QueryFilters filters = new QueryFilters(null, 2023, null, List.of(), null);

		assertThatThrownBy(() -> resolver.resolve("21학번 졸업학점", filters))
				.isInstanceOf(QueryFilterConflictException.class)
				.hasMessageContaining("admissionYear");
	}

	@Test
	void prefersLongestDepartmentNameAtTheSameQuestionPosition() {
		QueryCriteria criteria = resolver.resolve("2023년 입학한 국제경제학 학생", QueryFilters.empty());

		assertThat(criteria.department()).isEqualTo("국제경제학");
		assertThat(criteria.admissionYear()).isEqualTo(2023);
	}
}
