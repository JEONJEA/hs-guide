package com.hanshin.hsu_guide.chat.application;

import java.time.LocalDate;
import java.util.Optional;

/** Finds a current, stored source that explicitly supports the calculator's 3/4 attendance rule. */
public interface AttendanceRuleStore {

	Optional<AnswerSource> findThreeQuarterRule(LocalDate referenceDate);
}
