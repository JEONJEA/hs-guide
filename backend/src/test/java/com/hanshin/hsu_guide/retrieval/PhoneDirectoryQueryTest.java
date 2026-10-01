package com.hanshin.hsu_guide.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneDirectoryQueryTest {

	private final DepartmentDictionary dictionary = new DepartmentDictionary(
			List.of("사회복지학", "경영학", "AI·SW계열"),
			Map.of("사회복지학", List.of("사복", "사복과"), "AI·SW계열", List.of("AI·SW학")));

	@Test
	void keeps_organization_and_duty_words_of_phone_questions() {
		assertThat(terms("인권센터 전화번호 알려줘")).containsExactly(List.of("인권센터"));
		assertThat(terms("교내 보건실 전화번호가 뭐야?")).containsExactly(List.of("보건실"));
		assertThat(terms("보건실 실번호 알려줘")).containsExactly(List.of("보건실"));
		assertThat(terms("국가장학금 담당 부서 전화번호 알려줘")).containsExactly(List.of("국가장학금"));
		assertThat(terms("교무팀 학적 담당 전화번호 알려줘")).containsExactly(List.of("교무팀"), List.of("학적"));
		assertThat(terms("교무팀 학적담당 연락처")).containsExactly(List.of("교무팀"), List.of("학적담당"));
	}

	@Test
	void expands_departments_to_the_aliases_and_stems_used_in_rows() {
		assertThat(terms("사회복지학과 수업 담당 전화번호 알려줘")).containsExactly(
				List.of("사회복지학과", "사복", "사복과", "사회복지학", "사회복지"), List.of("수업"));
		assertThat(terms("경영학과 수업 담당 전화번호")).first().asList().contains("경영학", "경영");
		assertThat(terms("AI·SW학 학적 담당 전화번호")).first().asList().contains("aisw학", "aisw계열");
	}

	@Test
	void ignores_questions_that_do_not_ask_whom_to_contact() {
		for (String question : new String[] {"인권센터는 무슨 일을 해?", "2023학번 사회복지학 졸업요건", null}) {
			PhoneDirectoryQuery query = PhoneDirectoryQuery.from(question, dictionary);
			assertThat(query.asksContact()).as(question).isFalse();
			assertThat(query.isEmpty()).as(question).isTrue();
		}
	}

	@Test
	void location_questions_keep_their_place_words_out_of_the_terms_and_are_not_contact_questions() {
		PhoneDirectoryQuery where = PhoneDirectoryQuery.from("보건실 어디야?", dictionary);
		PhoneDirectoryQuery place = PhoneDirectoryQuery.from("학생복지팀 위치 알려줘", dictionary);
		PhoneDirectoryQuery leave = PhoneDirectoryQuery.from("휴학 신청은 어디서 해?", dictionary);

		assertThat(where.asksLocation()).isTrue();
		assertThat(where.asksContact()).isFalse();
		assertThat(where.termGroups()).containsExactly(List.of("보건실"));
		assertThat(place.termGroups()).containsExactly(List.of("학생복지팀"));
		assertThat(leave.termGroups()).containsExactly(List.of("휴학"), List.of("신청"));
		// A question naming both is a contact question.
		assertThat(PhoneDirectoryQuery.from("보건실 전화번호랑 위치", dictionary).asksLocation()).isFalse();
	}

	@Test
	void measured_duty_synonyms_also_match_the_names_used_in_rows() {
		assertThat(terms("장학금 담당 전화번호 알려줘")).containsExactly(List.of("장학금", "장학"));
		assertThat(terms("국가장학금 담당 전화번호")).containsExactly(List.of("국가장학금"));
		assertThat(terms("교무팀 수강 담당 연락처 알려줘")).containsExactly(List.of("교무팀"), List.of("수강", "수업"));
		// Not a contact or location question, so no directory terms at all.
		assertThat(PhoneDirectoryQuery.from("수강신청 방법 알려줘", dictionary).isEmpty()).isTrue();
	}

	@Test
	void treats_questions_about_the_responsible_office_as_contact_questions() {
		PhoneDirectoryQuery query = PhoneDirectoryQuery.from("국가장학금 담당 부서가 어디야?", dictionary);

		assertThat(query.asksContact()).isTrue();
		assertThat(query.termGroups()).containsExactly(List.of("국가장학금"));
	}

	private List<List<String>> terms(String question) {
		return PhoneDirectoryQuery.from(question, dictionary).termGroups();
	}
}
