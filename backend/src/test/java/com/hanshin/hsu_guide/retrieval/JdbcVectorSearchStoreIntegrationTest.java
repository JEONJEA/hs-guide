package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.PostgresIntegrationTestSupport;
import com.hanshin.hsu_guide.document.domain.DocumentType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class JdbcVectorSearchStoreIntegrationTest extends PostgresIntegrationTestSupport {

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private VectorSearchStore searchStore;

	@BeforeEach
	void cleanDatabase() {
		jdbcTemplate.update("DELETE FROM documents");
	}

	@Test
	void grade_lookup_prefers_the_requested_semester_calendar_over_a_more_similar_policy() {
		long calendar = insertDocument("2026년 학사일정", null, null, null, null, null, null, "ACADEMIC_GUIDE", "READY");
		long policy = insertDocument("시험 및 성적", null, null, null, null, null, null, "REGULATION", "READY");
		insertChunk(calendar, 0, "2026년 학사일정 > 1학기 > 성적조회\n기간: 2026-06-26 ~ 2026-06-29",
				3, 3, vector(0.9, 0.1), "{\"academicYear\":2026}");
		insertChunk(calendar, 1, "2026년 학사일정 > 2학기 > 성적조회\n기간: 2026-12-24 ~ 2026-12-28",
				4, 4, vector(0.5, 0.5), "{\"academicYear\":2026}");
		jdbcTemplate.update("UPDATE document_chunks SET heading = split_part(content, E'\\n', 1) WHERE document_id = ?", calendar);
		insertChunk(policy, 0, "성적조회와 이의신청 절차는 담당 교수에게 문의하세요.", 1, 1, vector(1, 0));

		var results = searchStore.search("2026년 2학기 기말고사 성적조회 언제야",
				criteria(null, null, 2026, List.of(), null), queryVector(1, 0), 1, 0.0);
		assertThat(results).singleElement().satisfies(chunk -> {
			assertThat(chunk.documentTitle()).isEqualTo("2026년 학사일정");
			assertThat(chunk.content()).contains("2학기", "2026-12-24");
			assertThat(chunk.pageStart()).isEqualTo(4);
		});
		var policies = searchStore.search("2026년 2학기 성적조회 언제야",
				criteria(null, null, 2026, List.of(DocumentType.REGULATION), null), queryVector(1, 0), 1, 0.0);
		assertThat(policies).singleElement().extracting(RetrievedChunk::documentTitle).isEqualTo("시험 및 성적");
	}

	@Test
	void calendar_year_in_the_chunk_is_respected_when_the_document_year_was_left_blank() {
		long calendar = insertDocument("연간 학사일정", null, null, null, null, null, null, "ACADEMIC_GUIDE", "READY");
		insertChunk(calendar, 0, "2026년 성적조회 2026-06-26", 1, 1, vector(1, 0), "{\"academicYear\":2026}");
		insertChunk(calendar, 1, "2027년 성적조회 2027-06-25", 2, 2, vector(0.5, 0.5), "{\"academicYear\":2027}");
		var results = searchStore.search("2027년 성적조회 언제야",
				criteria(null, null, 2027, List.of(), null), queryVector(1, 0), 5, 0.0);
		assertThat(results).singleElement().extracting(RetrievedChunk::content).isEqualTo("2027년 성적조회 2027-06-25");
	}

	@Test
	void prefers_the_requested_program_and_eligibility_over_similar_minor_rules() {
		long guide = insertDocument("학사 안내", null, null, null, null, null, null, "ACADEMIC_GUIDE", "READY");
		insertChunk(guide, 0, "4. 부전공 > 1) 신청 기간\n3월 초, 9월 초", 38, 38, vector(1, 0));
		insertChunk(guide, 1, "3. 복수전공 및 융합전공 > 3) 신청 자격\n2학기 이상 마친 자", 38, 38, vector(0.8, 0.2));
		jdbcTemplate.update("UPDATE document_chunks SET heading = split_part(content, E'\\n', 1) WHERE document_id = ?", guide);
		var results = searchStore.search("복수전공은 언제부터 신청할 수 있어?",
				criteria(null, 2021, null, List.of(), null), queryVector(1, 0), 1, 0.0);
		assertThat(results).singleElement().satisfies(chunk ->
				assertThat(chunk.content()).contains("복수전공", "2학기 이상").doesNotContain("3월 초"));
	}

	@Test
	void phone_question_ranks_the_row_naming_the_asked_organization_first() {
		long phones = insertDocument("교내 전화번호", null, null, null, null, null, null, "PHONE_DIRECTORY", "READY");
		long guide = insertDocument("대학생활 안내", null, null, null, null, null, null, "STUDENT_LIFE_GUIDE", "READY");
		insertPhoneRow(phones, 0, "교목실 > 교목실_담당", 1, vector(0.9, 0.1));
		insertPhoneRow(phones, 1, "인권센터 > 인권센터_담당", 2, vector(0.5, 0.5));
		insertChunk(guide, 0, "인권센터는 인권 상담을 지원합니다.", 30, 30, vector(1, 0));
		jdbcTemplate.update("UPDATE document_chunks SET heading = '인권센터 안내' WHERE document_id = ?", guide);

		var results = searchStore.search("인권센터 전화번호 알려줘",
				criteria(null, null, null, List.of(), null), queryVector(1, 0), 3, 0.0);

		// Only phone directory rows get the heading bonus; other chunks keep their vector order.
		assertThat(results).extracting(RetrievedChunk::heading)
				.containsExactly("인권센터 > 인권센터_담당", "인권센터 안내", "교목실 > 교목실_담당");
	}

	@Test
	void phone_question_prefers_the_row_matching_both_team_and_duty() {
		long phones = insertDocument("교내 전화번호", null, null, null, null, null, null, "PHONE_DIRECTORY", "READY");
		insertPhoneRow(phones, 0, "교무혁신처 > 학적담당: 독일어, 영미, 한국어", 5, vector(1, 0));
		insertPhoneRow(phones, 1, "교무혁신처 > 교무팀_수업담당", 3, vector(0.95, 0.05));
		insertPhoneRow(phones, 2, "교무혁신처 > 교무팀_학적담당", 3, vector(0.6, 0.4));

		var results = searchStore.search("교무팀 학적 담당 전화번호 알려줘",
				criteria(null, null, null, List.of(), null), queryVector(1, 0), 3, 0.0);

		assertThat(results).extracting(RetrievedChunk::heading).first().isEqualTo("교무혁신처 > 교무팀_학적담당");
		assertThat(results).extracting(RetrievedChunk::pageStart).first().isEqualTo(3);
	}

	@Test
	void phone_question_matches_department_aliases_written_in_rows() {
		long phones = insertDocument("교내 전화번호", null, null, null, null, null, null, "PHONE_DIRECTORY", "READY");
		insertPhoneRow(phones, 0, "교무혁신처 > 수업담당: 경영, 종교문화", 4, vector(1, 0));
		insertPhoneRow(phones, 1, "교무혁신처 > 학적담당: 종문,철학,사복,재활", 5, vector(0.9, 0.1));
		insertPhoneRow(phones, 2, "교무혁신처 > 수업담당: 사복, 재활, 특체", 5, vector(0.5, 0.5));

		var results = searchStore.search("사회복지학과 수업 담당 전화번호 알려줘",
				criteria("사회복지학", null, null, List.of(), null), queryVector(1, 0), 3, 0.0);

		assertThat(results).extracting(RetrievedChunk::heading).first().isEqualTo("교무혁신처 > 수업담당: 사복, 재활, 특체");
	}

	@Test
	void department_questions_rank_phone_rows_naming_the_major_after_other_documents() {
		long phones = insertDocument("교내 전화번호", null, null, null, null, null, null, "PHONE_DIRECTORY", "READY");
		long guide = insertDocument("대학생활 안내", null, null, null, null, null, null, "STUDENT_LIFE_GUIDE", "READY");
		insertPhoneRow(phones, 0, "교무혁신처 > 수업담당: 사복, 재활, 특체", 5, vector(1, 0));
		insertChunk(guide, 0, "졸업요건은 학칙과 학과 공지를 따른다.", 41, 41, vector(0.6, 0.4));

		var results = searchStore.search("사복 23학번 졸업요건 알려줘",
				criteria("사회복지학", 2023, null, List.of(), null), queryVector(1, 0), 2, 0.0);
		var phoneOnly = searchStore.search("사복 23학번 졸업요건 알려줘",
				criteria("사회복지학", 2023, null, List.of(DocumentType.PHONE_DIRECTORY), null), queryVector(1, 0), 2, 0.0);

		assertThat(results).extracting(RetrievedChunk::documentTitle).containsExactly("대학생활 안내", "교내 전화번호");
		assertThat(phoneOnly).singleElement().extracting(RetrievedChunk::documentTitle).isEqualTo("교내 전화번호");
	}

	@Test
	void location_question_prefers_other_documents_location_evidence_then_the_directory_row() {
		long phones = insertDocument("교내 전화번호", null, null, null, null, null, null, "PHONE_DIRECTORY", "READY");
		long guide = insertDocument("대학생활 안내", null, null, null, null, null, null, "STUDENT_LIFE_GUIDE", "READY");
		insertPhoneRow(phones, 0, "학생지원처 > 학생복지팀_장학 담당", 6, vector(0.7, 0.3));
		insertPhoneRow(phones, 1, "학생지원처 > 학생상담센터_담당", 6, vector(1, 0));
		insertChunk(guide, 0, "전화 번호: 031)379-0046\n위치: 경삼관 2층\n학 생 복 지 팀", 50, 50, vector(0.2, 0.8));
		insertChunk(guide, 1, "학생증 발급 안내", 50, 50, vector(0.99, 0.01));
		// Another office's box followed by a paragraph about the asked office (guidebook p74).
		insertChunk(guide, 2, "위치: 생활관(성빈학사) 1층(11204)\n생 활 관\n학생복지팀은 교육사업을 지원합니다.", 74, 74,
				vector(0.98, 0.02));

		var results = searchStore.search("학생복지팀 위치 알려줘",
				criteria(null, null, null, List.of(), null), queryVector(1, 0), 4, 0.0);

		assertThat(results).extracting(RetrievedChunk::content).first().asString().contains("경삼관 2층");
		assertThat(results.get(1).heading()).isEqualTo("학생지원처 > 학생복지팀_장학 담당");
		assertThat(results.subList(2, 4)).extracting(RetrievedChunk::pageStart).containsExactly(50, 74);
	}

	@Test
	void location_line_pattern_accepts_spaced_names_on_the_same_or_next_line_only() {
		java.util.regex.Pattern pattern = java.util.regex.Pattern.compile(
				JdbcVectorSearchStore.locationLinePattern("학생복지팀").replace("[[:space:]", "[\\s"));

		assertThat(pattern.matcher("위치: 경삼관 2층\n학 생 복 지 팀").find()).isTrue();
		assertThat(pattern.matcher("학생복지팀 위치: 경삼관 2층").find()).isTrue();
		assertThat(pattern.matcher("위치: 생활관 1층\n생 활 관\n학생복지팀은 …").find()).isFalse();
		assertThat(JdbcVectorSearchStore.locationLinePattern("대학원(경기)")).contains("\\(");
	}

	@Test
	void location_question_without_location_evidence_finds_the_directory_row_but_not_unrelated_rows() {
		long phones = insertDocument("교내 전화번호", null, null, null, null, null, null, "PHONE_DIRECTORY", "READY");
		long guide = insertDocument("대학생활 안내", null, null, null, null, null, null, "STUDENT_LIFE_GUIDE", "READY");
		insertPhoneRow(phones, 0, "학생지원처 > 학생복지팀_보건실", 6, vector(0.3, 0.7));
		insertPhoneRow(phones, 1, "학생지원처 > 학생상담센터_담당", 6, vector(1, 0));
		insertChunk(guide, 0, "휴학은 포털에서 신청한다.", 40, 40, vector(0.9, 0.1));

		var health = searchStore.search("보건실 어디야?",
				criteria(null, null, null, List.of(), null), queryVector(1, 0), 3, 0.0);
		var leave = searchStore.search("휴학 신청은 어디서 해?",
				criteria(null, null, null, List.of(), null), queryVector(1, 0), 1, 0.0);

		assertThat(health).extracting(RetrievedChunk::heading)
				.containsExactly("학생지원처 > 학생복지팀_보건실", "테스트 제목", "학생지원처 > 학생상담센터_담당");
		assertThat(leave).singleElement().extracting(RetrievedChunk::documentTitle).isEqualTo("대학생활 안내");
	}

	@Test
	void questions_without_a_phone_request_keep_vector_order() {
		long phones = insertDocument("교내 전화번호", null, null, null, null, null, null, "PHONE_DIRECTORY", "READY");
		long guide = insertDocument("대학생활 안내", null, null, null, null, null, null, "STUDENT_LIFE_GUIDE", "READY");
		insertPhoneRow(phones, 0, "인권센터 > 인권센터_담당", 2, vector(0.5, 0.5));
		insertChunk(guide, 0, "인권센터는 인권 상담을 지원합니다.", 30, 30, vector(1, 0));

		var results = searchStore.search("인권센터는 무슨 일을 해?",
				criteria(null, null, null, List.of(), null), queryVector(1, 0), 1, 0.0);

		assertThat(results).singleElement().extracting(RetrievedChunk::documentTitle).isEqualTo("대학생활 안내");
	}

	@Test
	void general_graduation_question_recovers_department_table_without_excluding_policy() {
		long guide = insertDocument("공통 정책", null, null, null, null, null, null, "ACADEMIC_GUIDE", "READY");
		long table = insertDocument("학점표", null, 2023, 2025, null, null, null, "GRADUATION_REQUIREMENTS", "READY");
		insertChunk(guide, 0, "졸업요건은 학칙과 학과 공지 참조", 41, 41, vector(1, 0));
		insertChunk(guide, 1, "다전공 의무화: 2025학년도 신입생부터 필수", 17, 17, vector(0.95, 0.05));
		insertChunk(table, 0, "사회복지학 48 57 6 33 36 130", 1, 1, vector(0.8, 0.2));
		insertChunk(table, 1, "경영학 48 57 6 33 36 130", 1, 1, vector(0.99, 0.01));
		var results = searchStore.search("사복 23 졸업요건 알려줘",
				criteria("사회복지학", 2023, null, List.of(), null), queryVector(1, 0), 2, 0.0);
		assertThat(results).anySatisfy(chunk -> assertThat(chunk.content()).contains("사회복지학 48"));
		assertThat(results).anySatisfy(chunk -> assertThat(chunk.documentTitle()).isEqualTo("공통 정책"));
	}

	@Test
	void excludes_navigation_chunks_marked_unsearchable() {
		long guide = insertDocument("학사 안내", null, null, null, null, null, null, "ACADEMIC_GUIDE", "READY");
		insertChunk(guide, 0, "10. 학사정보 안내", 41, 41, vector(1, 0), "{\"searchable\":false}");
		insertChunk(guide, 1, "학교 홈페이지에서 학사 공지 확인", 41, 41, vector(0.8, 0.2));
		assertThat(searchStore.search(criteria(null, null, null, List.of(), null), queryVector(1, 0), 5, 0.0))
				.extracting(RetrievedChunk::content).containsExactly("학교 홈페이지에서 학사 공지 확인");
	}

	@Test
	void reviewed_backfill_restores_section_context_without_changing_text_or_vectors() {
		long guide = insertDocument("검토한 가이드", null, null, null, 2026, null, null, "ACADEMIC_GUIDE", "READY");
		jdbcTemplate.update("UPDATE documents SET source_url = ? WHERE id = ?",
				"https://www.hs.ac.kr/bbs/kor/24/153131/artclView.do", guide);
		insertChunk(guide, 0, "3. 복수전공 및 융합전공", 37, 37, vector(1, 0));
		insertChunk(guide, 1, "3) 신청 자격\n2학기 이상 마친 자", 38, 38, vector(0.8, 0.2));
		insertChunk(guide, 2, "4. 부전공", 38, 38, vector(1, 0));
		insertChunk(guide, 3, "1) 신청 기간 : 3월 초, 9월 초", 38, 38, vector(0.9, 0.1));
		jdbcTemplate.update("UPDATE document_chunks SET heading = split_part(content, E'\\n', 1) WHERE document_id = ?", guide);
		var before = jdbcTemplate.queryForList("SELECT id, content, embedding::text, token_count FROM document_chunks ORDER BY id");
		jdbcTemplate.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
			org.springframework.jdbc.datasource.init.ScriptUtils.executeSqlScript(connection,
					new org.springframework.core.io.ClassPathResource("db/migration/V6__restore_reviewed_guide_section_context.sql"));
			return null;
		});
		assertThat(jdbcTemplate.queryForList("SELECT id, content, embedding::text, token_count FROM document_chunks ORDER BY id")).isEqualTo(before);
		assertThat(jdbcTemplate.queryForList("SELECT heading FROM document_chunks WHERE metadata ->> 'searchable' IS DISTINCT FROM 'false' ORDER BY chunk_index", String.class))
				.containsExactly("3. 복수전공 및 융합전공 > 3) 신청 자격", "4. 부전공 > 1) 신청 기간 : 3월 초, 9월 초");
	}

	@Test
	void compound_exam_query_retrieves_venue_as_well_as_test_details() {
		long doc = insertDocument("모집요강", null, null, null, null, null, null, "ADMISSION_GUIDE", "READY");
		insertChunk(doc, 0, "실기고사 준비물: 수험표와 신분증", 11, 11, vector(1, 0));
		insertChunk(doc, 1, "실기고사일 2026. 1. 9\n장소 : 경기캠퍼스 한울관", 8, 8, vector(0.8, 0.2));
		var result = searchStore.search("정시 실기고사는 언제, 어디서 봐?",
				criteria(null, null, null, List.of(), null), queryVector(1, 0), 1, 0.0);
		assertThat(result).singleElement().satisfies(chunk -> assertThat(chunk.content()).contains("한울관"));
	}

	@Test
	void preserves_ai_sw_merged_row_membership_separately_from_semiconductor_row() {
		long table = insertDocument("학점표", null, 2023, 2025, null, null, null, "GRADUATION_REQUIREMENTS", "READY");
		insertChunk(table, 0, """
				(별표 1-24) 계열·전공별 최소 전공 이수학점 현황(2024학번부터 적용)
				AI·SW
				계열
				AI·
				SW
				AI·SW학
				소프트웨어
				36 24 60 15 24 36 130
				인공지능
				데이터사이언스
				XR콘텐츠
				지능형IoT
				휴먼머신인터랙션
				AI시스템반도체학 12 48 60 6 33 36 130
				""", 2, 2, vector(1, 0));
		var result = searchStore.search(criteria(null, 2024, null, List.of(), null), queryVector(1, 0), 1, 0.0);
		assertThat(result).singleElement().satisfies(chunk -> {
			assertThat(chunk.content()).contains("소프트웨어·인공지능·데이터사이언스·XR콘텐츠·지능형IoT·휴먼머신인터랙션): 36 24 60 15 24 36 130");
			assertThat(chunk.content()).contains("AI시스템반도체학 (별도 행): 12 48 60 6 33 36 130");
			assertThat(chunk.pageStart()).isEqualTo(2);
		});
	}

	@Test
	void searchesCommonAndRequestedDepartmentButExcludesOtherDepartment() {
		long common = insertDocument("공통 문서", null, null, null, null, null, null, "ACADEMIC_GUIDE", "READY");
		long matching = insertDocument("컴퓨터 문서", "컴퓨터공학부", null, null, null, null, null, "ACADEMIC_GUIDE", "READY");
		long other = insertDocument("타학과 문서", "사회복지학", null, null, null, null, null, "ACADEMIC_GUIDE", "READY");
		long failed = insertDocument("실패 문서", null, null, null, null, null, null, "ACADEMIC_GUIDE", "FAILED");
		insertChunk(common, 0, "공통", 1, 1, vector(1.0, 0.0));
		insertChunk(matching, 0, "컴퓨터", 2, 3, vector(0.9, 0.1));
		insertChunk(other, 0, "타학과", 4, 4, vector(1.0, 0.0));
		insertChunk(failed, 0, "실패", 5, 5, vector(1.0, 0.0));

		List<RetrievedChunk> results = searchStore.search(
				criteria("컴퓨터공학부", null, null, List.of(), null),
				queryVector(1.0, 0.0),
				5,
				0.0);

		assertThat(results).extracting(RetrievedChunk::documentTitle)
				.containsExactly("공통 문서", "컴퓨터 문서");
		assertThat(results.get(1).pageStart()).isEqualTo(2);
		assertThat(results.get(1).pageEnd()).isEqualTo(3);
		assertThat(results.get(1).sourceUrl()).isEqualTo("https://www.hs.ac.kr/컴퓨터-문서");
		assertThat(results.getFirst().score()).isEqualTo(1.0);
	}

	@Test
	void appliesAdmissionAcademicEffectiveDateAndDocumentTypeFilters() {
		long matching = insertDocument(
				"적용 문서", null, 2023, 2025, 2026,
				LocalDate.of(2026, 1, 1), null, "GRADUATION_REQUIREMENTS", "READY");
		long oldAdmission = insertDocument(
				"과거 학번 문서", null, 2019, 2022, 2026,
				LocalDate.of(2026, 1, 1), null, "GRADUATION_REQUIREMENTS", "READY");
		long expired = insertDocument(
				"종료 문서", null, 2023, 2025, 2026,
				LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31), "GRADUATION_REQUIREMENTS", "READY");
		long wrongYear = insertDocument(
				"다른 학년도", null, 2023, 2025, 2025,
				LocalDate.of(2025, 1, 1), null, "GRADUATION_REQUIREMENTS", "READY");
		long wrongType = insertDocument(
				"다른 유형", null, 2023, 2025, 2026,
				LocalDate.of(2026, 1, 1), null, "SCHOLARSHIP_GUIDE", "READY");
		for (long documentId : List.of(matching, oldAdmission, expired, wrongYear, wrongType)) {
			insertChunk(documentId, 0, "본문 " + documentId, 1, 1, vector(1.0, 0.0));
		}

		List<RetrievedChunk> results = searchStore.search(
				criteria(
						null,
						2023,
						2026,
						List.of(DocumentType.GRADUATION_REQUIREMENTS),
						LocalDate.of(2026, 3, 1)),
				queryVector(1.0, 0.0),
				5,
				0.0);

		assertThat(results).extracting(RetrievedChunk::documentTitle).containsExactly("적용 문서");

		List<RetrievedChunk> upperBoundary = searchStore.search(
				criteria(
						null,
						2025,
						2026,
						List.of(DocumentType.GRADUATION_REQUIREMENTS),
						LocalDate.of(2026, 3, 1)),
				queryVector(1.0, 0.0),
				5,
				0.0);
		assertThat(upperBoundary).extracting(RetrievedChunk::documentTitle).containsExactly("적용 문서");

		List<RetrievedChunk> outsideRange = searchStore.search(
				criteria(
						null,
						2026,
						2026,
						List.of(DocumentType.GRADUATION_REQUIREMENTS),
						LocalDate.of(2026, 3, 1)),
				queryVector(1.0, 0.0),
				5,
				0.0);
		assertThat(outsideRange).isEmpty();
	}

	@Test
	void appliesChunkLevelAdmissionYearsInsideOneDocument() {
		long document = insertDocument(
				"학번별 표", null, 2019, 2022, null,
				null, null, "GRADUATION_REQUIREMENTS", "READY");
		insertChunk(document, 0, "2019 표", 1, 1, vector(1.0, 0.0),
				"{\"admissionYearFrom\": 2019, \"admissionYearTo\": 2020}");
		insertChunk(document, 1, "2021 표", 3, 3, vector(0.9, 0.1),
				"{\"admissionYearFrom\": 2021, \"admissionYearTo\": 2021}");
		insertChunk(document, 2, "학번 구분 없는 안내", 5, 5, vector(0.8, 0.2), "{}");

		List<RetrievedChunk> year2021 = searchStore.search(
				criteria(null, 2021, null, List.of(), null), queryVector(1.0, 0.0), 5, 0.0);
		List<RetrievedChunk> year2020 = searchStore.search(
				criteria(null, 2020, null, List.of(), null), queryVector(1.0, 0.0), 5, 0.0);
		List<RetrievedChunk> anyYear = searchStore.search(
				criteria(null, null, null, List.of(), null), queryVector(1.0, 0.0), 5, 0.0);

		assertThat(year2021).extracting(RetrievedChunk::pageStart).containsExactly(3, 5);
		assertThat(year2020).extracting(RetrievedChunk::pageStart).containsExactly(1, 5);
		assertThat(anyYear).extracting(RetrievedChunk::pageStart).containsExactly(1, 3, 5);
	}

	@Test
	void ordersByCosineDistanceAppliesThresholdAndTopK() {
		long document = insertDocument("벡터 문서", null, null, null, null, null, null, "GUIDE", "READY");
		insertChunk(document, 0, "가장 가까움", 1, 1, vector(1.0, 0.0));
		insertChunk(document, 1, "두 번째", 2, 2, vector(0.8, 0.2));
		insertChunk(document, 2, "임계값 미달", 3, 3, vector(0.0, 1.0));

		List<RetrievedChunk> results = searchStore.search(
				criteria(null, null, null, List.of(), null),
				queryVector(1.0, 0.0),
				2,
				0.5);

		assertThat(results).extracting(RetrievedChunk::content).containsExactly("가장 가까움", "두 번째");
		assertThat(results).extracting(RetrievedChunk::score).isSortedAccordingTo(java.util.Comparator.reverseOrder());
		assertThat(results).allSatisfy(result -> assertThat(result.score()).isGreaterThanOrEqualTo(0.5));
	}

	@Test
	void prependsNormalizedColumnMeaningFor2023To2025GraduationRequirementMatch() {
		long document = insertDocument(
				"졸업학점 표", null, 2023, 2025, null,
				null, null, "GRADUATION_REQUIREMENTS", "READY");
		String brokenHeader = "모 집 단 위 교 양 학 점 전 공 학 점 단 일 전 공 다 전 공";
		String matchingRow = "AI·SW학 36 24 60 15 24 36 130";
		insertChunk(document, 0, brokenHeader, 2, 2, vector(0.0, 1.0));
		insertChunk(document, 1, matchingRow, 2, 2, vector(1.0, 0.0));

		List<RetrievedChunk> results = searchStore.search(
				criteria(null, 2023, null, List.of(DocumentType.GRADUATION_REQUIREMENTS), null),
				queryVector(1.0, 0.0),
				1,
				0.0);

		assertThat(results).singleElement().satisfies(result -> {
			assertThat(result.content()).isEqualTo("""
					[표 숫자 열 구조]
					단일전공 계열공통학점 | 단일전공 전공학점 | 단일전공 합계 | 다전공 제1전공 계열공통학점 | 다전공 제1전공 전공학점 | 다전공 제2전공 전공학점 | 졸업학점
					※ 단일전공 계열공통학점은 같은 계열의 여러 전공이 한 칸을 공유한다. 숫자가 6개인 행은 첫 칸(계열공통학점)이 생략된 것이므로 첫 숫자가 단일전공 전공학점이고 둘째 숫자가 단일전공 합계이다.

					AI·SW학 36 24 60 15 24 36 130""");
			assertThat(result.content()).doesNotContain(brokenHeader);
			assertThat(result.pageStart()).isEqualTo(2);
			assertThat(result.pageEnd()).isEqualTo(2);
			assertThat(result.score()).isEqualTo(1.0);
		});
	}

	@Test
	void prependsNormalizedColumnMeaningFor2019To2022GraduationRequirementMatch() {
		long document = insertDocument(
				"졸업학점 표", null, 2019, 2022, null,
				null, null, "GRADUATION_REQUIREMENTS", "READY");
		String brokenHeader = "학 과 부 교 양 학 점 전 공 학 점 단 일 복 수";
		String matchingRow = "컴퓨터공학부 72 36 130";
		insertChunk(document, 0, brokenHeader, 3, 3, vector(0.0, 1.0));
		insertChunk(document, 1, matchingRow, 3, 3, vector(1.0, 0.0));

		List<RetrievedChunk> results = searchStore.search(
				criteria(null, 2021, null, List.of(DocumentType.GRADUATION_REQUIREMENTS), null),
				queryVector(1.0, 0.0),
				1,
				0.0);

		assertThat(results).singleElement().satisfies(result -> {
			assertThat(result.content()).isEqualTo("""
					[표 숫자 열 구조]
					단일전공 전공학점 | 복수전공 전공학점 | 졸업학점

					컴퓨터공학부 72 36 130""");
			assertThat(result.content()).doesNotContain(brokenHeader);
			assertThat(result.pageStart()).isEqualTo(3);
			assertThat(result.pageEnd()).isEqualTo(3);
			assertThat(result.score()).isEqualTo(1.0);
		});
	}

	@Test
	void keepsNonGraduationMatchContentUnchanged() {
		long document = insertDocument(
				"일반 안내", null, null, null, null,
				null, null, "ACADEMIC_GUIDE", "READY");
		insertChunk(document, 0, "페이지 첫 청크", 1, 1, vector(0.0, 1.0));
		insertChunk(document, 1, "검색된 본문", 1, 1, vector(1.0, 0.0));

		List<RetrievedChunk> results = searchStore.search(
				criteria(null, null, null, List.of(), null),
				queryVector(1.0, 0.0),
				1,
				0.0);

		assertThat(results).singleElement()
				.extracting(RetrievedChunk::content)
				.isEqualTo("검색된 본문");
	}

	private QueryCriteria criteria(
			String department,
			Integer admissionYear,
			Integer academicYear,
			List<DocumentType> types,
			LocalDate referenceDate) {
		return new QueryCriteria(department, admissionYear, academicYear, types, referenceDate);
	}

	private long insertDocument(
			String title,
			String department,
			Integer admissionYearFrom,
			Integer admissionYearTo,
			Integer academicYear,
			LocalDate effectiveFrom,
			LocalDate effectiveTo,
			String documentType,
			String status) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO documents (
				    title, original_file_name, document_type, category, department,
				    academic_year, admission_year_from, admission_year_to,
				    effective_from, effective_to, source_url, file_hash, status, page_count
				) VALUES (?, ?, ?, 'test', ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)
				RETURNING id
				""",
				Long.class,
				title,
				title + ".pdf",
				documentType,
				department,
				academicYear,
				admissionYearFrom,
				admissionYearTo,
				effectiveFrom,
				effectiveTo,
				"https://www.hs.ac.kr/" + title.replace(" ", "-"),
				sha(title),
				status);
	}

	private void insertPhoneRow(long documentId, int index, String heading, int page, String vector) {
		String[] parts = heading.split(" > ", 2);
		insertChunk(documentId, index, "소속: " + parts[0] + "\n업무명: " + parts[1] + "\n전화번호: 031-379-0000",
				page, page, vector);
		jdbcTemplate.update("UPDATE document_chunks SET heading = ? WHERE document_id = ? AND chunk_index = ?",
				heading, documentId, index);
	}

	private void insertChunk(long documentId, int index, String content, int pageStart, int pageEnd, String vector) {
		insertChunk(documentId, index, content, pageStart, pageEnd, vector, "{}");
	}

	private void insertChunk(
			long documentId,
			int index,
			String content,
			int pageStart,
			int pageEnd,
			String vector,
			String metadataJson) {
		jdbcTemplate.update("""
				INSERT INTO document_chunks (
				    document_id, chunk_index, content, heading,
				    page_start, page_end, token_count, metadata, embedding
				) VALUES (?, ?, ?, '테스트 제목', ?, ?, 10, ?::jsonb, ?::vector)
				""", documentId, index, content, pageStart, pageEnd, metadataJson, vector);
	}

	private String sha(String value) {
		return String.format("%064x", Math.abs(value.hashCode()));
	}

	private float[] queryVector(double first, double second) {
		float[] vector = new float[1536];
		vector[0] = (float) first;
		vector[1] = (float) second;
		return vector;
	}

	private String vector(double first, double second) {
		return IntStream.range(0, 1536)
				.mapToObj(index -> {
					if (index == 0) {
						return Double.toString(first);
					}
					if (index == 1) {
						return Double.toString(second);
					}
					return "0.0";
				})
				.collect(Collectors.joining(",", "[", "]"));
	}
}
