package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.QueryFilters;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AttendanceAssistantTest {

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-10-02T00:00:00Z"), ZoneId.of("Asia/Seoul"));
	private static final AnswerSource SOURCE = new AnswerSource("출결", 1, 1, "https://hs.ac.kr/kor/4916/subview.do");
	private final AttendanceAssistant assistant = new AttendanceAssistant(date -> Optional.of(SOURCE), CLOCK, 15);

	@Test
	void asksForFrequencyAndCarriesTheOriginalQuestionAndSource() {
		var answer = ask("몇 번부터 빠져야 F야?", null);
		assertThat(answer.status()).isEqualTo(ChatStatus.NEEDS_CLARIFICATION);
		assertThat(answer.clarification().originalQuestion()).isEqualTo("몇 번부터 빠져야 F야?");
		assertThat(answer.clarification().missingFields()).containsExactly("weeklySessions");
		assertThat(answer.answer()).contains("15주", "수업시간이 같은");
		assertThat(answer.sources()).containsExactly(SOURCE);
	}

	@Test
	void computesBothButtonsWithStrictlyMoreThanOneQuarterAbsent() {
		FollowUp pending = new FollowUp("몇 번 결석하면 에프야?", QueryFilters.empty());
		var once = ask("주 1회", pending);
		assertThat(once.status()).isEqualTo(ChatStatus.ANSWERED);
		assertThat(once.answer()).contains("4회 결석부터", "총 15회", "12회 이상", "최대 3회");
		assertThat(once.clarification()).isNull();
		assertThat(once.sources()).containsExactly(SOURCE);
		var twice = ask("주 2회", pending);
		assertThat(twice.answer()).contains("8회 결석부터", "총 30회", "23회 이상", "최대 7회");
	}

	@Test
	void handlesFrequencyAlreadyInTheQuestionAndTypedSelections() {
		assertThat(ask("일주일에 1번듣는 수업 몇 번부터 빠져야 F야?", null).answer()).contains("4회 결석부터");
		var pending = new FollowUp("수업 몇 번 빼먹으면 에프야?", QueryFilters.empty());
		assertThat(ask("두 번이요", pending).answer()).contains("8회 결석부터");
		assertThat(ask("주 3회", pending).status()).isEqualTo(ChatStatus.NEEDS_CLARIFICATION);
	}

	@Test
	void differentDurationsUseHoursAndUnrelatedQuestionsLeaveTheFlow() {
		var pending = new FollowUp("몇 번 빠지면 F야?", QueryFilters.empty());
		var different = ask("수업시간이 서로 달라요", pending);
		assertThat(different.status()).isEqualTo(ChatStatus.ANSWERED);
		assertThat(different.answer()).contains("시간의 합", "25%를 초과").doesNotContain("4회", "8회");
		assertThat(ask("휴학은 최대 몇 학기까지 돼?", pending)).isNull();
		assertThat(ask("F 받은 과목 재수강할 수 있어?", null)).isNull();
		assertThat(ask("주 1회", null)).isNull();
	}

	@Test
	void requiresStoredEvidenceAndAllowsAConfiguredSemesterLength() {
		var noSource = new AttendanceAssistant(date -> Optional.empty(), CLOCK, 15);
		assertThat(noSource.tryAnswer("몇 번 결석하면 F야?", QueryFilters.empty(), null).status())
				.isEqualTo(ChatStatus.INSUFFICIENT_EVIDENCE);
		var sixteenWeeks = new AttendanceAssistant(date -> Optional.of(SOURCE), CLOCK, 16);
		assertThat(sixteenWeeks.tryAnswer("주 1회 수업 몇 번 결석하면 F야?", QueryFilters.empty(), null).answer())
				.contains("총 16회", "5회 결석부터", "최대 4회");
	}

	private ChatOutcome ask(String question, FollowUp followUp) {
		return assistant.tryAnswer(question, QueryFilters.empty(), followUp);
	}
}
