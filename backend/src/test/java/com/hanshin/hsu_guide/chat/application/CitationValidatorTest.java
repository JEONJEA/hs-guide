package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.retrieval.RetrievedChunk;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CitationValidatorTest {

	private final CitationValidator validator = new CitationValidator();
	private final GroundedContext context = GroundedContext.from(List.of(
			chunk(1, 10, 3, 3),
			chunk(2, 10, 4, 5)));

	@Test
	void acceptsOnlyRetrievedSourceIdsAndPreservesCitationOrder() {
		CitationValidation validation = validator.validateAnswered(
				new AnswerDraft(AnswerDecision.ANSWERED, " 근거 있는 답변 ", List.of("S2", "S1", "S2")),
				context);

		assertThat(validation.valid()).isTrue();
		assertThat(validation.answer()).isEqualTo("근거 있는 답변");
		assertThat(validation.citedSources()).extracting(GroundedSource::sourceId)
				.containsExactly("S2", "S1");
	}

	@Test
	void removesInternalSourceIdCitationsFromAnswerText() {
		CitationValidation validation = validator.validateAnswered(
				new AnswerDraft(
						AnswerDecision.ANSWERED,
						"신청 기간입니다. (S1, S2)\n군휴학은 별도입니다. [S2]",
						List.of("S1", "S2")),
				context);

		assertThat(validation.valid()).isTrue();
		assertThat(validation.answer()).isEqualTo("신청 기간입니다.\n군휴학은 별도입니다.");
	}

	@Test
	void preservesOrdinaryTextContainingSFollowedByNumbers() {
		CitationValidation validation = validator.validateAnswered(
				new AnswerDraft(
						AnswerDecision.ANSWERED,
						"S101 강의실과 S1 교과목을 확인하세요.",
						List.of("S1")),
				context);

		assertThat(validation.answer()).isEqualTo("S101 강의실과 S1 교과목을 확인하세요.");
	}

	@Test
	void rejectsAnswerContainingOnlyInternalSourceIdCitations() {
		CitationValidation validation = validator.validateAnswered(
				new AnswerDraft(AnswerDecision.ANSWERED, "(S1)", List.of("S1")),
				context);

		assertThat(validation.valid()).isFalse();
	}

	@Test
	void rejectsMissingUnknownOrBlankCitations() {
		assertThat(validator.validateAnswered(
				new AnswerDraft(AnswerDecision.ANSWERED, "답변", List.of()), context).valid()).isFalse();
		assertThat(validator.validateAnswered(
				new AnswerDraft(AnswerDecision.ANSWERED, "답변", List.of("S99")), context).valid()).isFalse();
		assertThat(validator.validateAnswered(
				new AnswerDraft(AnswerDecision.ANSWERED, "답변", List.of(" ")), context).valid()).isFalse();
	}

	@Test
	void rejectsBlankOrNonAnsweredDraft() {
		assertThat(validator.validateAnswered(
				new AnswerDraft(AnswerDecision.ANSWERED, " ", List.of("S1")), context).valid()).isFalse();
		assertThat(validator.validateAnswered(
				new AnswerDraft(AnswerDecision.INSUFFICIENT_EVIDENCE, "없음", List.of("S1")), context).valid()).isFalse();
	}

	private RetrievedChunk chunk(long chunkId, long documentId, int pageStart, int pageEnd) {
		return new RetrievedChunk(
				chunkId,
				documentId,
				"본문",
				"제목",
				pageStart,
				pageEnd,
				"문서",
				"https://www.hs.ac.kr/source",
				0.1,
				0.9);
	}
}
