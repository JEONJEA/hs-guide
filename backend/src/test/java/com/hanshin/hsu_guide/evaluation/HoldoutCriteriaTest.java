package com.hanshin.hsu_guide.evaluation;

import com.hanshin.hsu_guide.chat.application.*;
import com.hanshin.hsu_guide.retrieval.*;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HoldoutCriteriaTest {
	@Test
	void resolvesEveryHoldoutIncludingCorrectionsWithoutCallingRetrievalOrModels() throws Exception {
		var resolver = new QueryFilterResolver(new DepartmentDictionary(
				List.of("컴퓨터공학부", "사회복지학"),
				Map.of("컴퓨터공학부", List.of("컴공"), "사회복지학", List.of("사복"))));
		// Null dependencies deliberately make any accidental retrieval/model call fail this test.
		var service = new ChatService(resolver, new ClarificationPolicy(), null, null, null,
				new RetrievalProperties(5, 0, List.of("컴퓨터공학부", "사회복지학"), List.of()), Clock.systemUTC());
		try (var stream = getClass().getResourceAsStream("/hsu-rag-holdout.yaml")) {
			var dataset = new EvaluationDatasetLoader().load(stream.readAllBytes());
			for (var c : dataset.cases()) {
				var prepared = service.prepare(c.question(), c.filters().toQueryFilters(), null);
				for (String turn : c.turns()) {
					assertThat(prepared.needsClarification()).as(c.id() + " intermediate turn").isTrue();
					var previous = prepared.criteria();
					prepared = service.prepare(turn, QueryFilters.empty(), new FollowUp(prepared.originalQuestion(),
							new QueryFilters(previous.department(), previous.admissionYear(), previous.academicYear(),
									previous.documentTypes(), null)));
				}
				var actual = prepared.criteria();
				assertThat(new ExpectedCriteria(actual.department(), actual.admissionYear(), actual.academicYear(),
						actual.documentTypes())).as(c.id()).isEqualTo(c.expectedCriteria());
				assertThat(prepared.needsClarification()).as(c.id()).isFalse();
			}
		}
	}
}
