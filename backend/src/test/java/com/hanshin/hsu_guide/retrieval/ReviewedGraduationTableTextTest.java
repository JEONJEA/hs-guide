package com.hanshin.hsu_guide.retrieval;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewedGraduationTableTextTest {

	private static final String TABLE = """
			(별표 1-24) 계열·전공별 최소 전공 이수학점 현황(2024학번부터 적용)
			AI·SW 계열 AI· SW AI·SW학 소프트웨어 36 24 60 15 24 36 130
			인공지능 데이터사이언스 XR콘텐츠 지능형IoT 휴먼머신인터랙션
			AI시스템반도체학 12 48 60 6 33 36 130
			다른 계열의 본문
			""";

	@Test
	void attachesColumnNamesToBothRowsWithoutLosingTheirMembership() {
		String result = ReviewedGraduationTableText.normalize(TABLE);
		assertThat(result).contains("AI·SW계열에는 AI·SW학과 AI시스템반도체학의 두 기준이 있습니다.");
		assertThat(result).contains("소프트웨어·인공지능·데이터사이언스·XR콘텐츠·지능형IoT·휴먼머신인터랙션): 36 24 60 15 24 36 130");
		assertThat(result).contains("AI·SW학: 단일전공 계열공통학점 36학점; 단일전공 전공학점 24학점; 단일전공 합계 60학점; 다전공 제1전공 계열공통학점 15학점; 다전공 제1전공 전공학점 24학점; 다전공 제2전공 전공학점 36학점; 졸업학점 130학점");
		assertThat(result).contains("AI시스템반도체학: 단일전공 계열공통학점 12학점; 단일전공 전공학점 48학점; 단일전공 합계 60학점; 다전공 제1전공 계열공통학점 6학점; 다전공 제1전공 전공학점 33학점; 다전공 제2전공 전공학점 36학점; 졸업학점 130학점");
		assertThat(result).endsWith("다른 계열의 본문\n");
	}

	@Test
	void labelsValuesExtractedFromTheSourceInsteadOfHardcodingKnownCredits() {
		// Deliberately synthetic values to detect a hardcoded answer in the normalizer.
		String changed = TABLE.replace("36 24 60 15 24 36 130", "30 20 50 10 20 30 120")
				.replace("12 48 60 6 33 36 130", "18 42 60 9 30 33 132");
		String result = ReviewedGraduationTableText.normalize(changed);
		assertThat(result).contains("AI·SW학: 단일전공 계열공통학점 30학점; 단일전공 전공학점 20학점");
		assertThat(result).contains("AI시스템반도체학: 단일전공 계열공통학점 18학점; 단일전공 전공학점 42학점");
		assertThat(result).contains("졸업학점 120학점", "졸업학점 132학점");
	}

	@Test
	void leavesUnreviewedYearsAndIncompleteLayoutsUnchanged() {
		String otherYear = TABLE.replace("2024학번", "2023학번");
		String incomplete = TABLE.replace("12 48 60 6 33 36 130", "48 60 6 33 36 130");
		assertThat(ReviewedGraduationTableText.normalize(otherYear)).isEqualTo(otherYear);
		assertThat(ReviewedGraduationTableText.normalize(incomplete)).isEqualTo(incomplete);
	}
}
