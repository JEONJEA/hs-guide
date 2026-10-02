package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.QueryFilters;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** A local clarification/calculation flow; it never calls an embedding or answer model. */
public final class AttendanceAssistant {

	public static final String WEEKLY_SESSIONS = "weeklySessions";
	private static final Pattern ABSENCE = Pattern.compile("결석|빠지|빠져|빠질|빠졌|빼먹|빼면|안가|안들|출석미달|출석실격");
	private static final Pattern LIMIT = Pattern.compile("몇|얼마|f|에프|낙제|실격|미달|가능|허용|까지");
	private static final Pattern FREQUENCY = Pattern.compile("(?:일주일|매주|주)(?:에)?([12한두])(?:번|회)");
	private static final Pattern SELECTION = Pattern.compile("(?:(?:일주일|매주|주)(?:에)?)?[0-9한두]+(?:번|회)?(?:야|이야|예요|이에요|이요|요)?[.!?]*");
	private final AttendanceRuleStore rules;
	private final Clock clock;
	private final int semesterWeeks;

	public AttendanceAssistant(AttendanceRuleStore rules, Clock clock, int semesterWeeks) {
		if (semesterWeeks < 1 || semesterWeeks > 52) throw new IllegalArgumentException("Invalid semester weeks.");
		this.rules = rules;
		this.clock = clock;
		this.semesterWeeks = semesterWeeks;
	}

	/** Returns null when this is an unrelated question, preserving the normal RAG flow. */
	public ChatOutcome tryAnswer(String question, QueryFilters filters, FollowUp followUp) {
		String text = compact(question);
		boolean continuing = followUp != null && isAttendanceLimit(followUp.originalQuestion())
				&& (SELECTION.matcher(text).matches() || differentDurations(text));
		if (!continuing && !isAttendanceLimit(question)) return null;
		String original = continuing ? followUp.originalQuestion() : question;
		var source = rules.findThreeQuarterRule(LocalDate.now(clock));
		if (source.isEmpty()) {
			return new ChatOutcome("등록된 출결 문서에서 계산에 필요한 출석 기준을 확인할 수 없습니다.",
					ChatStatus.INSUFFICIENT_EVIDENCE, List.of(), new RetrievalSummary(1, 0));
		}
		List<AnswerSource> sources = List.of(source.get());
		if (differentDurations(text)) {
			return new ChatOutcome("수업마다 시간이 다르면 결석 횟수만으로 계산할 수 없어요. "
					+ "한 학기 총 수업시간의 75% 이상 출석해야 하므로, 결석한 시간의 합이 총 수업시간의 25%를 초과하면 출석 실격에 해당합니다. "
					+ "강의계획서의 총 수업시간과 실제 결석 시간을 기준으로 확인해 주세요.",
					ChatStatus.ANSWERED, sources, new RetrievalSummary(1, 1));
		}
		Integer weekly = frequency(text, continuing);
		if (weekly == null) {
			return new ChatOutcome("주에 몇 번 수업하나요?\n아래에서 선택해 주세요. "
					+ semesterWeeks + "주 수업이며, 매번 수업시간이 같은 경우를 기준으로 계산합니다.",
					ChatStatus.NEEDS_CLARIFICATION, sources, new RetrievalSummary(1, 1),
					new ClarificationState(original, List.of(WEEKLY_SESSIONS),
							filters == null ? QueryFilters.empty() : filters));
		}
		int total = semesterWeeks * weekly;
		int allowedAbsences = total / 4;
		int requiredAttendance = total - allowedAbsences;
		return new ChatOutcome("주 " + weekly + "회, " + semesterWeeks + "주 동안 매번 같은 시간으로 진행되는 수업을 기준으로 계산하면, "
				+ (allowedAbsences + 1) + "회 결석부터 출석 실격(성적 불인정)에 해당합니다.\n\n"
				+ "총 " + total + "회 중 " + requiredAttendance + "회 이상 출석해야 하며, 결석은 최대 " + allowedAbsences + "회까지입니다. "
				+ "공식 기준은 총 수업시간의 75% 이상 출석입니다. 실제 수업 주수나 회차별 시간이 다르면 결과가 달라질 수 있습니다.",
				ChatStatus.ANSWERED, sources, new RetrievalSummary(1, 1));
	}

	private static boolean isAttendanceLimit(String question) {
		String text = compact(question);
		return ABSENCE.matcher(text).find() && LIMIT.matcher(text).find();
	}

	private static boolean differentDurations(String text) {
		return text.contains("시간") && (text.contains("달라") || text.contains("다르") || text.contains("다른"));
	}

	private static Integer frequency(String text, boolean continuing) {
		var match = FREQUENCY.matcher(text);
		if (match.find()) return match.group(1).matches("1|한") ? 1 : 2;
		if (continuing && SELECTION.matcher(text).matches()) {
			if (text.matches("(?:1|한)(?:번|회)?(?:야|이야|예요|이에요|이요|요)?[.!?]*")) return 1;
			if (text.matches("(?:2|두)(?:번|회)?(?:야|이야|예요|이에요|이요|요)?[.!?]*")) return 2;
		}
		return null;
	}

	private static String compact(String value) {
		return value == null ? "" : value.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
	}
}
