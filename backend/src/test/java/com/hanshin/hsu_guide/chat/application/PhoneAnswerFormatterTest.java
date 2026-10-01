package com.hanshin.hsu_guide.chat.application;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Inputs are answer shapes seen in phone directory evaluation runs (docs/evaluation/results). */
class PhoneAnswerFormatterTest {

	@Test
	void turns_a_copied_row_into_one_sentence() {
		assertThat(PhoneAnswerFormatter.format("""
				소속: 학생지원처
				업무명: 학생복지팀_국가장학금 담당
				전화번호: 031-379-0042
				실번호: 6204-2"""))
				.isEqualTo("학생지원처 학생복지팀_국가장학금 담당 전화번호는 031-379-0042이고, 실번호는 6204-2입니다.");
	}

	@Test
	void lists_every_number_of_a_duty_with_several_rows() {
		assertThat(PhoneAnswerFormatter.format("""
				다음과 같이 안내드립니다.

				소속: 인권센터
				업무명: 인권센터_담당
				- 전화번호: 031-379-0807 | 실번호: 6125
				- 전화번호: 031-379-0825 | 실번호: 6125"""))
				.isEqualTo("""
						다음과 같이 안내드립니다.

						인권센터 인권센터_담당 번호는 다음과 같습니다.
						- 전화번호 031-379-0807, 실번호 6125
						- 전화번호 031-379-0825, 실번호 6125""");
	}

	@Test
	void keeps_separate_rows_and_the_text_around_them() {
		assertThat(PhoneAnswerFormatter.format("""
				다음은 ‘학적 담당’ 관련 연락처입니다.

				- 소속: 교무혁신처
				  업무명: 교무팀_학적담당
				  전화번호: 031-379-0022
				  실번호: 6204-1

				- 소속: 교무혁신처
				  업무명: 학적담당: 종문,철학,사복
				  전화번호: 031-379-0500
				  실번호: 6204

				전공을 알려 주시면 해당 담당 번호를 안내해 드리겠습니다."""))
				.isEqualTo("""
						다음은 ‘학적 담당’ 관련 연락처입니다.

						- 교무혁신처 교무팀_학적담당 전화번호는 031-379-0022이고, 실번호는 6204-1입니다.

						- 교무혁신처 학적담당: 종문,철학,사복 전화번호는 031-379-0500이고, 실번호는 6204입니다.

						전공을 알려 주시면 해당 담당 번호를 안내해 드리겠습니다.""");
	}

	@Test
	void splits_rows_written_back_to_back_and_keeps_room_only_rows() {
		assertThat(PhoneAnswerFormatter.format("""
				소속: 교무혁신처
				업무명: 교무팀_수업담당
				전화번호: 031-379-0024 | 실번호: 6204-1
				소속: 강사휴게실
				업무명: 강사휴게실
				실번호: 18518-1"""))
				.isEqualTo("""
						교무혁신처 교무팀_수업담당 전화번호는 031-379-0024이고, 실번호는 6204-1입니다.
						강사휴게실 강사휴게실 실번호는 18518-1입니다.""");
	}

	@Test
	void drops_field_labels_written_inside_a_line() {
		assertThat(PhoneAnswerFormatter.format(
				"- 학생지원처, 업무명: 학생복지팀_장학 담당, 전화번호: 031-379-0044, 실번호: 6204-2"))
				.isEqualTo("- 학생지원처 학생복지팀_장학 담당 전화번호는 031-379-0044이고, 실번호는 6204-2입니다.");
		assertThat(PhoneAnswerFormatter.format(
				"- 교무혁신처 / 업무명: 교무팀_학적담당 담당 전화번호는 031-379-0022이고, 실번호는 6204-1입니다."))
				.isEqualTo("- 교무혁신처 교무팀_학적담당 담당 전화번호는 031-379-0022이고, 실번호는 6204-1입니다.");
		assertThat(PhoneAnswerFormatter.format("- 대학원(경기), 업무명: 교학팀_입학, 등록, 장학, 수업, 전화번호: 031-379-0133, 실번호: 2108"))
				.isEqualTo("- 대학원(경기) 교학팀_입학, 등록, 장학, 수업 전화번호는 031-379-0133이고, 실번호는 2108입니다.");
		// Shapes from evaluation run 20261001-192508: a label after a plain space, and fields inside a field value.
		assertThat(PhoneAnswerFormatter.format(
				"교무혁신처 업무명: 수업담당: 경영, 종교문화 전화번호는 031-379-0570이고, 실번호는 6204입니다."))
				.isEqualTo("교무혁신처 수업담당: 경영, 종교문화 전화번호는 031-379-0570이고, 실번호는 6204입니다.");
		assertThat(PhoneAnswerFormatter.format(
				"소속: 학생지원처, 업무명: 학생복지팀_보건실의 전화번호는 031-379-0775이고, 실번호는 17106입니다."))
				.isEqualTo("학생지원처 학생복지팀_보건실의 전화번호는 031-379-0775이고, 실번호는 17106입니다.");
		// Two numbers in a guidebook range are left as written.
		assertThat(PhoneAnswerFormatter.format("학생복지팀 전화번호: 031)379-0046, 0047"))
				.isEqualTo("학생복지팀 전화번호: 031)379-0046, 0047");
	}

	@Test
	void leaves_sentences_alone_and_only_replaces_separators_next_to_numbers() {
		String sentence = "학생지원처 학생복지팀 보건실 담당 전화번호는 031-379-0775이고, 실번호는 17106입니다.";

		assertThat(PhoneAnswerFormatter.format(sentence)).isEqualTo(sentence);
		assertThat(PhoneAnswerFormatter.format("보건실 전화번호는 031-379-0775 | 실번호 17106입니다."))
				.isEqualTo("보건실 전화번호는 031-379-0775, 실번호 17106입니다.");
		assertThat(PhoneAnswerFormatter.format("A | B 중에서 고르세요.")).isEqualTo("A | B 중에서 고르세요.");
		assertThat(PhoneAnswerFormatter.format(null)).isNull();
	}
}
