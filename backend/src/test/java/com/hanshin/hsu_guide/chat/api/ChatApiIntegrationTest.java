package com.hanshin.hsu_guide.chat.api;

import com.hanshin.hsu_guide.PostgresIntegrationTestSupport;
import com.hanshin.hsu_guide.chat.application.AnswerDecision;
import com.hanshin.hsu_guide.chat.application.AnswerDraft;
import com.hanshin.hsu_guide.chat.application.AnswerGenerationUnavailableException;
import com.hanshin.hsu_guide.chat.application.GroundedAnswerGenerator;
import com.hanshin.hsu_guide.chat.application.GroundedContext;
import com.hanshin.hsu_guide.ingestion.embedding.ChunkEmbeddingClient;
import com.hanshin.hsu_guide.ingestion.embedding.EmbeddingFailureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ChatApiIntegrationTest.ChatTestConfiguration.class)
class ChatApiIntegrationTest extends PostgresIntegrationTestSupport {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private TestEmbeddingClient embeddingClient;

	@Autowired
	private TestAnswerGenerator answerGenerator;

	@BeforeEach
	void cleanDatabase() {
		jdbcTemplate.update("DELETE FROM documents");
		embeddingClient.reset();
		answerGenerator.reset();
	}

	@Test
	void returnsBothOfficialHomepagesWithoutEmbeddingOrGeneration() throws Exception {
		for (var entry : java.util.Map.of("sW중심대학 홈페이지 어디야?", "https://swuniv.hs.ac.kr/",
				"한신대 IPP 사업단 링크 알려줘", "https://ipp.hs.ac.kr/index.do").entrySet()) {
			mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
					.content(objectMapper.writeValueAsString(java.util.Map.of("question", entry.getKey()))))
					.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ANSWERED"))
					.andExpect(jsonPath("$.sources").isEmpty())
					.andExpect(jsonPath("$.links[0].url").value(entry.getValue()))
					.andExpect(jsonPath("$.retrieval.topK").value(0));
		}
		assertThat(embeddingClient.calls).isZero();
		assertThat(answerGenerator.calls).isZero();
	}

	@Test
	void continuesLinkTargetClarificationAndChecksWhetherTheLinkIsStillActive() throws Exception {
		var first = mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"사업단 홈페이지 어디야?\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEEDS_CLARIFICATION"))
				.andExpect(jsonPath("$.clarification.missingFields[0]").value("linkTarget"))
				.andExpect(jsonPath("$.clarification.choices.length()").value(2))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		var clarification = objectMapper.readTree(first).get("clarification");
		String request = objectMapper.writeValueAsString(java.util.Map.of("question", "IPP사업단이요", "clarification", clarification));
		mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content(request))
				.andExpect(status().isOk()).andExpect(jsonPath("$.links[0].url").value("https://ipp.hs.ac.kr/index.do"));
		jdbcTemplate.update("UPDATE official_links SET is_active = FALSE WHERE canonical_url = ?", "https://ipp.hs.ac.kr/index.do");
		try {
			mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content(request))
					.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INSUFFICIENT_EVIDENCE"))
					.andExpect(jsonPath("$.links").isEmpty());
		} finally {
			jdbcTemplate.update("UPDATE official_links SET is_active = TRUE WHERE canonical_url = ?", "https://ipp.hs.ac.kr/index.do");
		}
		assertThat(embeddingClient.calls).isZero();
		assertThat(answerGenerator.calls).isZero();
	}

	@Test
	void searchesContentAndAddsOfficialLinksToMixedQuestions() throws Exception {
		insertReadyChunk("사업단 모집 안내", "GUIDE", "모집 마감일은 10월 18일입니다.", 1, 1);
		mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"SW사업단 모집 마감일과 홈페이지 링크 알려줘\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ANSWERED"))
				.andExpect(jsonPath("$.sources[0].document").value("사업단 모집 안내"))
				.andExpect(jsonPath("$.links[0].url").value("https://swuniv.hs.ac.kr/"));
		assertThat(embeddingClient.calls).isEqualTo(1);
		assertThat(answerGenerator.calls).isEqualTo(1);
	}

	@Test
	void returnsNoLinkForUnknownTargetsAndKeepsPhysicalAddressQueriesInRag() throws Exception {
		mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"미등록기관 홈페이지 알려줘\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INSUFFICIENT_EVIDENCE"))
				.andExpect(jsonPath("$.links").isEmpty());
		assertThat(embeddingClient.calls).isZero();
		mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"SW사업단 방문 주소 알려줘\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.links").isEmpty());
		assertThat(embeddingClient.calls).isEqualTo(1);
	}

	@Test
	void keepsItManagementDistinctThroughClarificationAndDatabaseFiltering() throws Exception {
		insertReadyChunk("IT경영학 전공 안내", "GRADUATION_REQUIREMENTS", "IT경영학 60 36 130", 3, 3);
		insertReadyChunk("경영학 전공 안내", "GRADUATION_REQUIREMENTS", "경영학 60 36 130", 3, 3);
		jdbcTemplate.update("UPDATE documents SET department = ?, admission_year_from = 2019, admission_year_to = 2022 WHERE title = ?",
				"IT경영학", "IT경영학 전공 안내");
		jdbcTemplate.update("UPDATE documents SET department = ? WHERE title = ?", "경영학", "경영학 전공 안내");
		var first = mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"IT경영학과 졸업학점 알려줘\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEEDS_CLARIFICATION"))
				.andExpect(jsonPath("$.clarification.resolvedFilters.department").value("IT경영학"))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		var clarification = objectMapper.readTree(first).get("clarification");
		mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(java.util.Map.of("question", "21학번", "clarification", clarification))))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ANSWERED"))
				.andExpect(jsonPath("$.sources[0].document").value("IT경영학 전공 안내"));
		assertThat(answerGenerator.context.criteria().department()).isEqualTo("IT경영학");
		assertThat(answerGenerator.context.criteria().admissionYear()).isEqualTo(2021);
		assertThat(answerGenerator.context.sources()).hasSize(1);
	}

	@Test
	void asksAboutUnknownDepartmentsInsteadOfSearchingForASubstring() throws Exception {
		mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"문화경영학과 21학번 졸업학점 알려줘\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NEEDS_CLARIFICATION"))
				.andExpect(jsonPath("$.clarification.missingFields[0]").value("department"));
		assertThat(embeddingClient.calls).isZero();
		assertThat(answerGenerator.calls).isZero();
	}

	@Test
	void filtersRegistrationAndOpeningDatesByBothDocumentAndChunkYears() throws Exception {
		insertReadyChunk("2026년 학사일정", "2026년 수강신청·개강 일정", 1, 1);
		insertReadyChunk("연간 학사일정", "2027년 수강신청·개강 일정", 2, 2);
		jdbcTemplate.update("UPDATE documents SET academic_year = 2026 WHERE title = '2026년 학사일정'");
		jdbcTemplate.update("UPDATE document_chunks SET metadata = '{\"academicYear\":2027}'::jsonb "
				+ "WHERE document_id = (SELECT id FROM documents WHERE title = '연간 학사일정')");
		for (String question : List.of("2027년 수강신청 언제야", "2027년 개강 언제야",
				"2023년에 입학했는데 2027년 수강신청 언제야")) {
			mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
					.content(objectMapper.writeValueAsString(java.util.Map.of("question", question))))
					.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ANSWERED"))
					.andExpect(jsonPath("$.sources[0].document").value("연간 학사일정"))
					.andExpect(jsonPath("$.sources[0].pageStart").value(2));
			assertThat(answerGenerator.context.criteria().academicYear()).isEqualTo(2027);
			assertThat(answerGenerator.context.sources()).hasSize(1);
		}
		assertThat(answerGenerator.context.criteria().admissionYear()).isEqualTo(2023);
		answerGenerator.reset();
		mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"2028년 수강신청 언제야\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INSUFFICIENT_EVIDENCE"))
				.andExpect(jsonPath("$.sources").isEmpty());
		assertThat(answerGenerator.calls).isZero();
	}

	@Test
	void attendanceChoicesCalculateWithoutEmbeddingOrGenerationAndKeepTheStoredSource() throws Exception {
		insertAttendance();
		var first = mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"몇 번부터 빠져야 F야?\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("NEEDS_CLARIFICATION"))
				.andExpect(jsonPath("$.clarification.missingFields[0]").value("weeklySessions"))
				.andExpect(jsonPath("$.clarification.choices[0].label").value("주 1회"))
				.andExpect(jsonPath("$.clarification.choices[1].label").value("주 2회"))
				.andExpect(jsonPath("$.sources[0].document").value("출결"))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		var clarification = objectMapper.readTree(first).get("clarification");
		for (String choice : List.of("주 1회", "주 2회", "수업시간이 서로 달라요")) {
			var result = mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
					.content(objectMapper.writeValueAsString(java.util.Map.of("question", choice, "clarification", clarification))))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.status").value("ANSWERED"))
					.andExpect(jsonPath("$.clarification").doesNotExist())
					.andExpect(jsonPath("$.sources[0].sourceUrl").value("https://hs.ac.kr/kor/4916/subview.do"))
					.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
			String answer = objectMapper.readTree(result).get("answer").asString();
			assertThat(answer).contains(choice.equals("주 1회") ? "4회 결석부터"
					: choice.equals("주 2회") ? "8회 결석부터" : "시간의 합");
		}
		assertThat(embeddingClient.calls).isZero();
		assertThat(answerGenerator.calls).isZero();
	}

	@Test
	void attendanceDoesNotInventSourcesOrUseFailedExpiredOrChangedRules() throws Exception {
		assertAttendanceUnavailable();
		insertAttendance();
		jdbcTemplate.update("UPDATE documents SET status = 'FAILED'");
		assertAttendanceUnavailable();
		jdbcTemplate.update("UPDATE documents SET status = 'READY', effective_to = DATE '2000-01-01'");
		assertAttendanceUnavailable();
		jdbcTemplate.update("UPDATE documents SET effective_to = NULL, source_url = 'https://example.com/kor/4916/subview.do'");
		assertAttendanceUnavailable();
		jdbcTemplate.update("UPDATE documents SET source_url = 'https://hs.ac.kr/kor/4916/subview.do'");
		jdbcTemplate.update("UPDATE document_chunks SET content = replace(content, '3/4', '4/5')");
		assertAttendanceUnavailable();
		assertThat(embeddingClient.calls).isZero();
		assertThat(answerGenerator.calls).isZero();
	}

	@Test
	void changingTopicAfterAttendanceClarificationStillUsesNormalChat() throws Exception {
		insertReadyChunk("휴학 안내", "휴학은 통산 6학기까지 가능합니다.", 2, 3);
		mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content("""
				{"question":"휴학은 최대 몇 학기 가능해?", "clarification":{
				 "originalQuestion":"몇 번 빠지면 F야?", "missingFields":["weeklySessions"],
				 "resolvedFilters":{}, "choices":[{"label":"주 1회","value":"주 1회"}]}}
				"""))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ANSWERED"))
				.andExpect(jsonPath("$.answer").value("휴학은 통산 6학기까지 가능합니다."));
		assertThat(embeddingClient.calls).isEqualTo(1);
		assertThat(answerGenerator.calls).isEqualTo(1);
	}

	private void insertAttendance() {
		insertReadyChunk("출결", "REGULATION", "출석 실격\n한 학기 간 수업시간 수의 3/4이상 수강하지 않으면 출석실격으로 해당과목 성적을 인정하지 아니한다.", 1, 1);
		jdbcTemplate.update("UPDATE documents SET source_url = 'https://hs.ac.kr/kor/4916/subview.do' WHERE title = '출결'");
	}

	private void assertAttendanceUnavailable() throws Exception {
		mockMvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"주 1회 수업 몇 번 빠지면 F야?\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INSUFFICIENT_EVIDENCE"))
				.andExpect(jsonPath("$.sources").isEmpty());
	}

	@Test
	void returnsGroundedAnswerWithServerVerifiedDocumentPageAndUrl() throws Exception {
		insertReadyChunk("휴학 안내", "휴학은 통산 6학기까지 가능합니다.", 2, 3);

		mockMvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"question":"휴학은 최대 몇 학기 가능한가요?"}
						"""))
				.andExpect(status().isOk())
				.andExpect(header().exists("X-Trace-Id"))
				.andExpect(jsonPath("$.status").value("ANSWERED"))
				.andExpect(jsonPath("$.answer").value("휴학은 통산 6학기까지 가능합니다."))
				.andExpect(jsonPath("$.sources[0].document").value("휴학 안내"))
				.andExpect(jsonPath("$.sources[0].pageStart").value(2))
				.andExpect(jsonPath("$.sources[0].pageEnd").value(3))
				.andExpect(jsonPath("$.sources[0].sourceUrl").value("https://www.hs.ac.kr/leave"))
				.andExpect(jsonPath("$.retrieval.topK").value(5))
				.andExpect(jsonPath("$.retrieval.returnedChunkCount").value(1));

		assertThat(answerGenerator.context.sources()).hasSize(1);
		assertThat(answerGenerator.context.sources().getFirst().sourceId()).isEqualTo("S1");
	}

	@Test
	void returnsInsufficientEvidenceWithoutCallingModelWhenNoChunkMatches() throws Exception {
		mockMvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"등록되지 않은 질문\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("INSUFFICIENT_EVIDENCE"))
				.andExpect(jsonPath("$.answer").value("등록된 한신대학교 문서에서 확인할 수 없습니다."))
				.andExpect(jsonPath("$.sources").isEmpty())
				.andExpect(jsonPath("$.retrieval.returnedChunkCount").value(0));

		assertThat(answerGenerator.calls).isZero();
		assertThat(embeddingClient.calls).isEqualTo(1);
	}

	@Test
	void requestsClarificationBeforeEmbeddingOrModelCall() throws Exception {
		mockMvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"졸업요건을 알려줘\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("NEEDS_CLARIFICATION"))
				.andExpect(jsonPath("$.answer").value(
						"정확한 졸업요건을 확인하려면 학과와 입학 연도(학번)를 알려주세요."))
				.andExpect(jsonPath("$.sources").isEmpty())
				.andExpect(jsonPath("$.retrieval.returnedChunkCount").value(0))
				.andExpect(jsonPath("$.clarification.originalQuestion").value("졸업요건을 알려줘"))
				.andExpect(jsonPath("$.clarification.missingFields[0]").value("department"))
				.andExpect(jsonPath("$.clarification.missingFields[1]").value("admissionYear"))
				.andExpect(jsonPath("$.clarification.resolvedFilters.documentTypes").isEmpty());

		assertThat(embeddingClient.calls).isZero();
		assertThat(answerGenerator.calls).isZero();
	}

	@Test
	void continuesOriginalQuestionWhenClientEchoesClarification() throws Exception {
		insertReadyChunk("졸업학점 표", "GRADUATION_REQUIREMENTS", "(2021학번부터 적용) 컴퓨터공학부 72 36 130", 3, 3);
		answerGenerator.draft = new AnswerDraft(AnswerDecision.ANSWERED, "단일전공 72학점입니다.", List.of("S1"));

		String firstResponse = mockMvc.perform(post("/api/chat")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"question\":\"컴공 졸업요건 알려줘\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("NEEDS_CLARIFICATION"))
				.andExpect(jsonPath("$.clarification.missingFields[0]").value("admissionYear"))
				.andExpect(jsonPath("$.clarification.resolvedFilters.department").value("컴퓨터공학부"))
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		String echoed = objectMapper.readTree(firstResponse).get("clarification").toString();

		mockMvc.perform(post("/api/chat")
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"question\":\"21학번이요\",\"clarification\":" + echoed + "}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ANSWERED"))
				.andExpect(jsonPath("$.answer").value("단일전공 72학점입니다."))
				.andExpect(jsonPath("$.sources[0].document").value("졸업학점 표"))
				.andExpect(jsonPath("$.clarification").isEmpty());

		assertThat(answerGenerator.question).isEqualTo("컴공 졸업요건 알려줘\n21학번이요");
		assertThat(embeddingClient.calls).isEqualTo(1);
	}

	@Test
	void rejectsClarificationWithoutOriginalQuestion() throws Exception {
		mockMvc.perform(post("/api/chat")
						.contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"question":"21학번이요","clarification":{"originalQuestion":" ","resolvedFilters":{}}}
								"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
	}

	@Test
	void blocksHallucinatedCitationAndInvalidStructuredOutput() throws Exception {
		insertReadyChunk("휴학 안내", "휴학 본문", 1, 1);
		answerGenerator.draft = new AnswerDraft(AnswerDecision.ANSWERED, "근거 없는 답변", List.of("S99"));

		mockMvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"휴학 질문\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("INSUFFICIENT_EVIDENCE"))
				.andExpect(jsonPath("$.sources").isEmpty());

		answerGenerator.invalidOutput = true;
		mockMvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"다른 휴학 질문\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("INSUFFICIENT_EVIDENCE"));
	}

	@Test
	void rejectsFilterConflictAndInvalidQuestion() throws Exception {
		mockMvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{
						  "question":"2023학번 졸업요건",
						  "filters":{"admissionYear":2022}
						}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("QUERY_FILTER_CONFLICT"))
				.andExpect(jsonPath("$.field").value("admissionYear"));

		mockMvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\" \"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
				.andExpect(jsonPath("$.errors.question").exists());
	}

	@Test
	void mapsEmbeddingAndAnswerProviderFailuresToServiceUnavailable() throws Exception {
		insertReadyChunk("휴학 안내", "휴학 본문", 1, 1);
		embeddingClient.failure = new EmbeddingFailureException();
		mockMvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"휴학 질문\"}"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("EMBEDDING_UNAVAILABLE"));

		embeddingClient.failure = null;
		answerGenerator.failure = new AnswerGenerationUnavailableException(new IllegalStateException("private"));
		mockMvc.perform(post("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"휴학 질문\"}"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("ANSWER_GENERATION_UNAVAILABLE"))
				.andExpect(jsonPath("$.detail").value("답변 생성 서비스를 일시적으로 사용할 수 없습니다."));
	}

	@Test
	void publishesChatContractInOpenApi() throws Exception {
		mockMvc.perform(get("/v3/api-docs"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.paths['/api/chat'].post").exists())
				.andExpect(jsonPath("$.paths['/api/chat'].post.responses['200']").exists())
				.andExpect(jsonPath("$.paths['/api/chat'].post.responses['400']").exists())
				.andExpect(jsonPath("$.paths['/api/chat'].post.responses['503']").exists())
				.andExpect(jsonPath("$.components.schemas.ChatRequest.properties.question").exists())
				.andExpect(jsonPath("$.components.schemas.ChatResponse.properties.sources").exists());
	}

	private void insertReadyChunk(String title, String content, int pageStart, int pageEnd) {
		insertReadyChunk(title, "ACADEMIC_GUIDE", content, pageStart, pageEnd);
	}

	private void insertReadyChunk(String title, String documentType, String content, int pageStart, int pageEnd) {
		Long documentId = jdbcTemplate.queryForObject("""
				INSERT INTO documents (
				    title, original_file_name, document_type, category,
				    source_url, file_hash, status, page_count
				) VALUES (?, ?, ?, '학적', ?, ?, 'READY', ?)
				RETURNING id
				""",
				Long.class,
				title,
				title + ".pdf",
				documentType,
				"https://www.hs.ac.kr/leave",
				String.format("%064x", Math.abs(title.hashCode())),
				pageEnd);
		jdbcTemplate.update("""
				INSERT INTO document_chunks (
				    document_id, chunk_index, content, heading,
				    page_start, page_end, token_count, metadata, embedding
				) VALUES (?, 0, ?, '휴학', ?, ?, 20, '{}'::jsonb, ?::vector)
				""", documentId, content, pageStart, pageEnd, vector());
	}

	private String vector() {
		return IntStream.range(0, 1536)
				.mapToObj(index -> index == 0 ? "1.0" : "0.0")
				.collect(Collectors.joining(",", "[", "]"));
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class ChatTestConfiguration {

		@Bean
		@Primary
		TestEmbeddingClient testEmbeddingClient() {
			return new TestEmbeddingClient();
		}

		@Bean
		@Primary
		TestAnswerGenerator testAnswerGenerator() {
			return new TestAnswerGenerator();
		}
	}

	static final class TestEmbeddingClient implements ChunkEmbeddingClient {
		private int calls;
		private RuntimeException failure;

		@Override
		public List<float[]> embed(List<String> contents) {
			calls++;
			if (failure != null) {
				throw failure;
			}
			float[] vector = new float[1536];
			vector[0] = 1.0f;
			return List.of(vector);
		}

		void reset() {
			calls = 0;
			failure = null;
		}
	}

	static final class TestAnswerGenerator implements GroundedAnswerGenerator {
		private int calls;
		private String question;
		private GroundedContext context;
		private AnswerDraft draft;
		private RuntimeException failure;
		private boolean invalidOutput;

		@Override
		public AnswerDraft generate(String question, GroundedContext context) {
			calls++;
			this.question = question;
			this.context = context;
			if (failure != null) {
				throw failure;
			}
			if (invalidOutput) {
				throw new com.hanshin.hsu_guide.chat.application.InvalidAnswerDraftException();
			}
			return draft;
		}

		void reset() {
			calls = 0;
			question = null;
			context = null;
			draft = new AnswerDraft(
					AnswerDecision.ANSWERED,
					"휴학은 통산 6학기까지 가능합니다.",
					List.of("S1"));
			failure = null;
			invalidOutput = false;
		}
	}
}
