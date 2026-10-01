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
	void treats_questions_about_the_responsible_office_as_contact_questions() {
		PhoneDirectoryQuery query = PhoneDirectoryQuery.from("국가장학금 담당 부서가 어디야?", dictionary);

		assertThat(query.asksContact()).isTrue();
		assertThat(query.termGroups()).containsExactly(List.of("국가장학금"));
	}

	private List<List<String>> terms(String question) {
		return PhoneDirectoryQuery.from(question, dictionary).termGroups();
	}
}
