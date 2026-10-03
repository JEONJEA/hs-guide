package com.hanshin.hsu_guide.retrieval;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;

class AcademicCalendarQueryTest {
	@Test
	void recognizes_grade_lookup_wording_without_confusing_it_with_the_exam_schedule() {
		for (String question : List.of("2026년 성적 조회기간 언제야", "기말고사 성적조회는 언제야",
				"2026년 2학기 성적조회 언제야", "성적 확인은 언제 할 수 있어?", "성적 열람 기간", "성적 이의신청 기간")) {
			assertThat(AcademicCalendarQuery.from(question).topicPattern()).as(question).contains("조회");
		}
		assertThat(AcademicCalendarQuery.from("2026년 2학기 성적조회 언제야").semesterPattern())
				.isEqualTo("2[[:space:]]*학기");
	}

	@Test
	void does_not_promote_calendars_for_grade_policies_or_other_questions() {
		assertThat(AcademicCalendarQuery.from("성적 이의신청 절차 알려줘").active()).isFalse();
		assertThat(AcademicCalendarQuery.from("성적 평가 기준은 뭐야").active()).isFalse();
		assertThat(AcademicCalendarQuery.from("장학금 이의신청 기간 언제야").active()).isFalse();
		assertThat(AcademicCalendarQuery.from("졸업하려면 몇 학점이야").active()).isFalse();
	}
}
