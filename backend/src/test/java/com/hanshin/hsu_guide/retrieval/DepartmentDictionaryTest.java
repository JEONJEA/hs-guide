package com.hanshin.hsu_guide.retrieval;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DepartmentDictionaryTest {

	private final DepartmentDictionary dictionary = new DepartmentDictionary(
			List.of("컴퓨터공학부", "AI·SW계열", "AI시스템반도체학", "사회복지학", "경제학", "국제경제학"),
			Map.of(
					"컴퓨터공학부", List.of("컴공", "컴공과", "컴퓨터공학과"),
					"AI·SW계열", List.of("AI·SW", "AI·SW학"),
					"사회복지학", List.of("사복")));

	@Test
	void doesNotTreatPartOfAnUnknownNameAsAKnownDepartment() {
		var names = new DepartmentDictionary(List.of("경영학", "경제학", "사회학", "철학", "사회복지학"));
		for (String question : List.of("IT경영학과 졸업학점", "문화경영학과 21학번", "국제경제학과 졸업요건",
				"한국사회학과 졸업학점", "사회복지학술대회", "철학자에게 물어봐")) {
			assertThat(names.findMentionedIn(question)).as(question).isEmpty();
		}
		assertThat(names.findMentionedIn("문화경영학과와 경제학과의 차이"))
				.containsExactly("경제학");
	}

	@Test
	void keepsKoreanParticlesSpacingAndCompactStudentQuestions() {
		for (String question : List.of("컴퓨터 공학부의 졸업학점", "21학번컴공졸업학점", "저는컴공입니다",
				"컴공과20년도 입학생인데 졸업학점", "컴공전공학점", "컴공이요", "컴공인데요")) {
			assertThat(dictionary.findMentionedIn(question)).as(question).containsExactly("컴퓨터공학부");
		}
		for (String question : List.of("사복23학번", "아니사복이요", "사회복지학과의 수업 담당 전화번호")) {
			assertThat(dictionary.findMentionedIn(question)).as(question).containsExactly("사회복지학");
		}
		assertThat(dictionary.findMentionedIn("컴공과 사복 중 졸업학점 비교"))
				.containsExactly("컴퓨터공학부", "사회복지학");
	}

	@Test
	void resolvesAliasesToCanonicalDepartment() {
		assertThat(dictionary.findMentionedIn("21학번 컴공 졸업요건")).containsExactly("컴퓨터공학부");
		assertThat(dictionary.findMentionedIn("컴공과 졸업학점")).containsExactly("컴퓨터공학부");
		assertThat(dictionary.findMentionedIn("컴퓨터공학과 복수전공")).containsExactly("컴퓨터공학부");
		assertThat(dictionary.findMentionedIn("사복 전공학점")).containsExactly("사회복지학");
		assertThat(dictionary.canonicalize("컴공")).isEqualTo("컴퓨터공학부");
	}

	@Test
	void unifiesAiSwSpellings() {
		for (String question : List.of("AI SW 졸업학점", "AI•SW학 전공", "ai sw학과", "AISW 계열", "AI·SW계열")) {
			assertThat(dictionary.findMentionedIn(question)).as(question).containsExactly("AI·SW계열");
		}
		assertThat(dictionary.findMentionedIn("AI시스템반도체학 졸업요건")).containsExactly("AI시스템반도체학");
	}

	@Test
	void countsSeveralNamesForOneDepartmentOnce() {
		assertThat(dictionary.findMentionedIn("컴공, 그러니까 컴퓨터공학부")).containsExactly("컴퓨터공학부");
		assertThat(dictionary.findMentionedIn("국제경제학 학생")).containsExactly("국제경제학");
	}

	@Test
	void rejectsAliasesForUnknownOrDifferentDepartments() {
		assertThatThrownBy(() -> new DepartmentDictionary(List.of("경제학"), Map.of("경영학", List.of("경영"))))
				.hasMessageContaining("not a known department");
		assertThatThrownBy(() -> new DepartmentDictionary(
				List.of("경제학", "국제경제학"),
				Map.of("국제경제학", List.of("경제학"))))
				.hasMessageContaining("already refers to 경제학");
	}
}
