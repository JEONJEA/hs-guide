package com.hanshin.hsu_guide.evaluation;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class ExpectedFactTest {
	@Test
	void bindsSubjectScopeAttributeValueAndUnitWithinTheSameSentence() {
		var fact = new ExpectedFact("2025 한국어문학 단일전공", "한국어문학", "단일전공", "2025|25학번", "48", "학점", List.of());
		assertThat(fact.matches("2025학번 한국어문학 단일전공은 48 학점입니다.")).isTrue();
		assertThat(fact.matches("2025학번 한국어문학 단일전공은 148학점입니다.")).isFalse();
		assertThat(fact.matches("2025학번 한국어문학 단일전공은 48학점이 아니라 72학점입니다.")).isFalse();
		assertThat(fact.matches("2025학번 한국어문학 단일전공은 72학점입니다. 다른 학과는 48학점입니다.")).isFalse();
		assertThat(fact.matches("2023학번 한국어문학 단일전공은 48학점입니다.")).isFalse();
	}
}
