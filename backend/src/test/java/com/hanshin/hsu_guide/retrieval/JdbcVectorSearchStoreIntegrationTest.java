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
