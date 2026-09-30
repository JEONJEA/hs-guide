package com.hanshin.hsu_guide.evaluation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EvaluationScoringTest {

	private static final ExpectedSource LEAVE_PAGE_1 = new ExpectedSource("휴학 안내", List.of(1), "leave");
	private static final ExpectedSource GUIDEBOOK_PAGE_40 = new ExpectedSource("가이드북", List.of(40), "leave");
	private static final ExpectedSource RETURN_PAGE_1 = new ExpectedSource("복학 안내", List.of(1), null);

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
	void percentileUsesNearestRank() {
		List<Long> values = List.of(50L, 10L, 40L, 20L, 30L);

		assertThat(EvaluationScoring.percentile(values, 50)).isEqualTo(30L);
		assertThat(EvaluationScoring.percentile(values, 95)).isEqualTo(50L);
		assertThat(EvaluationScoring.percentile(List.of(), 50)).isNull();
	}
}
