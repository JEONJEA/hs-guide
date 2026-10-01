package com.hanshin.hsu_guide.evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EvaluationScoringTest {

	private static final ExpectedSource LEAVE_PAGE_1 = new ExpectedSource("휴학 안내", List.of(1), "leave");
	private static final ExpectedSource GUIDEBOOK_PAGE_40 = new ExpectedSource("가이드북", List.of(40), "leave");
	private static final ExpectedSource RETURN_PAGE_1 = new ExpectedSource("복학 안내", List.of(1), null);

	@Test
	void same_page_does_not_count_as_evidence_for_another_program_or_another_clause() {
		var expected = List.of(new ExpectedSource("가이드북", List.of(38), "eligibility", "복수전공", "2학기.*마친"));
		var minor = new SourceLocation("가이드북", 38, 38, "4. 부전공 > 신청 자격", "4학년 최종학기");
		var fee = new SourceLocation("가이드북", 38, 38, "3. 복수전공 > 등록금 안내", "더 많은 등록금 납부");
		var eligible = new SourceLocation("가이드북", 38, 38, "3. 복수전공 > 신청 자격", "2학기 이상 마친 자");
		assertThat(EvaluationScoring.isRelevant(minor, expected)).isFalse();
		assertThat(EvaluationScoring.isRelevant(fee, expected)).isFalse();
		assertThat(EvaluationScoring.isRelevant(eligible, expected)).isTrue();
		assertThat(EvaluationScoring.isRelevant(new SourceLocation("가이드북", 38, 38), expected)).isFalse();
	}

	@Test
	void compound_question_requires_both_time_and_venue_evidence() {
		var expected = List.of(
				new ExpectedSource("모집요강", List.of(8, 11), "time", null, "1\\.\\s*9"),
				new ExpectedSource("모집요강", List.of(8), "venue", null, "장소.*한울관"));
		var time = new SourceLocation("모집요강", 11, 11, "실기고사", "2026. 1. 9(금)");
		var unrelated = new SourceLocation("모집요강", 8, 8, "전형일정", "서류 제출 안내");
		assertThat(EvaluationScoring.groupRecall(List.of(time, unrelated), expected)).isEqualTo(0.5);
	}

	@Test
	void relevanceRequiresSameDocumentAndOverlappingPageRange() {
		assertThat(EvaluationScoring.isRelevant(new SourceLocation("휴학 안내", 1, 2), List.of(LEAVE_PAGE_1))).isTrue();
		assertThat(EvaluationScoring.isRelevant(new SourceLocation("휴학 안내", 2, 3), List.of(LEAVE_PAGE_1))).isFalse();
		assertThat(EvaluationScoring.isRelevant(new SourceLocation("복학 안내", 1, 1), List.of(LEAVE_PAGE_1))).isFalse();
	}

	@Test
	void firstRelevantRankIsOneBasedAndNullWhenMissing() {
		List<SourceLocation> retrieved = List.of(
				new SourceLocation("복학 안내", 2, 2),
				new SourceLocation("가이드북", 39, 40),
				new SourceLocation("휴학 안내", 1, 1));

		assertThat(EvaluationScoring.firstRelevantRank(retrieved, List.of(LEAVE_PAGE_1, GUIDEBOOK_PAGE_40))).isEqualTo(2);
		assertThat(EvaluationScoring.firstRelevantRank(retrieved.subList(0, 1), List.of(LEAVE_PAGE_1))).isNull();
	}

	@Test
	void recallCountsAlternativeSourcesInOneGroupOnce() {
		List<ExpectedSource> expected = List.of(LEAVE_PAGE_1, GUIDEBOOK_PAGE_40, RETURN_PAGE_1);

		assertThat(EvaluationScoring.groupRecall(List.of(new SourceLocation("가이드북", 40, 40)), expected))
				.isEqualTo(0.5);
		assertThat(EvaluationScoring.groupRecall(List.of(
				new SourceLocation("휴학 안내", 1, 1),
				new SourceLocation("가이드북", 40, 40),
				new SourceLocation("복학 안내", 1, 1)), expected))
				.isEqualTo(1.0);
		assertThat(EvaluationScoring.groupRecall(List.of(), List.of())).isNull();
	}

	@Test
	void flagsTextWithAlmostNoHangulAsUnreadable() {
		assertThat(EvaluationScoring.isUnreadable("일반휴학은 1년 또는 1학기 단위로 실시하되")).isFalse();
		assertThat(EvaluationScoring.isUnreadable("[표 숫자 열 구조]\n단일전공 전공학점 | 72 36 130")).isFalse();
		assertThat(EvaluationScoring.isUnreadable("ÄÑZ³l aJ D:VW£VVÑGfR6ÑÊÆ'÷\\^Ñ c»Á ·¥w¸ %")).isTrue();
		assertThat(EvaluationScoring.isUnreadable("   ")).isTrue();
	}

	@Test
	void keywordAndForbiddenPhraseChecksIgnoreWhitespace() {
		String answer = "도서자료는 10 권까지 14일간 대출할 수 있습니다.";

		assertThat(EvaluationScoring.missingKeywords(answer, List.of("10권", "14일", "연장"))).containsExactly("연장");
		assertThat(EvaluationScoring.forbiddenPhrasesFound("휴학은 무제한 으로 가능합니다", List.of("무제한으로 가능")))
				.containsExactly("무제한으로 가능");
		assertThat(EvaluationScoring.missingKeywords(null, List.of("A"))).containsExactly("A");
	}

	@Test
	void phoneAnswerFormatCatchesCopiedFieldLinesAndSeparators() {
		List<String> format = List.of("^\\s*[-*•]?\\s*(소속|업무명)\\s*:", "\\|");

		assertThat(EvaluationScoring.patternsFound("인권센터 담당 전화번호는 031-379-0807이고, 실번호는 6125입니다.", format))
				.isEmpty();
		assertThat(EvaluationScoring.patternsFound("다음과 같습니다.\n소속: 인권센터\n업무명: 인권센터_담당", format))
				.containsExactly(format.getFirst());
		assertThat(EvaluationScoring.patternsFound("- 전화번호: 031-379-0807 | 실번호: 6125", format))
				.containsExactly(format.getLast());
		assertThat(EvaluationScoring.patternsFound("학적담당: 종문, 철학 행의 번호입니다.", format)).isEmpty();
		assertThat(EvaluationScoring.patternsFound(null, format)).isEmpty();
	}

	@Test
	void percentileUsesNearestRank() {
		List<Long> values = List.of(50L, 10L, 40L, 20L, 30L);

		assertThat(EvaluationScoring.percentile(values, 50)).isEqualTo(30L);
		assertThat(EvaluationScoring.percentile(values, 95)).isEqualTo(50L);
		assertThat(EvaluationScoring.percentile(List.of(), 50)).isNull();
	}
}
