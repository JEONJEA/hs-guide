package com.hanshin.hsu_guide.retrieval;

import com.hanshin.hsu_guide.chat.application.ChatService;
import com.hanshin.hsu_guide.chat.application.CitationValidator;
import com.hanshin.hsu_guide.chat.application.ClarificationPolicy;
import com.hanshin.hsu_guide.chat.application.FollowUp;
import com.hanshin.hsu_guide.chat.application.GroundedAnswerGenerator;
import com.hanshin.hsu_guide.evaluation.EvaluationDatasetLoader;
import com.hanshin.hsu_guide.evaluation.OutcomeStatus;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.PropertiesPropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

/** Loads the real dictionary without starting the server, database, or model clients. */
class ConfiguredDepartmentDictionaryTest {
	private DepartmentDictionary dictionary() {
		var yaml = new YamlPropertiesFactoryBean();
		yaml.setResources(new ClassPathResource("application.yaml"));
		var properties = yaml.getObject();
		// Resolve only the dictionary; no environment variables or provider credentials are needed.
		properties.setProperty("hsu.retrieval.top-k", "5");
		properties.setProperty("hsu.retrieval.min-score", "0.0");
		var source = new PropertiesPropertySource("application", properties);
		var settings = new Binder(ConfigurationPropertySources.from(source))
				.bind("hsu.retrieval", RetrievalProperties.class).get();
		return new DepartmentDictionary(settings.departments(), settings.aliasesByDepartment());
	}

	@Test
	void recognizesReviewedNamesWithoutMergingDifferentDepartments() {
		var names = dictionary();
		for (String name : List.of("IT경영학", "독일어문화학", "독어독문화학", "한중문화콘텐츠학과",
				"영미문화학", "영어영문학", "사회학", "재활학", "재활상담학", "중국어문화학",
				"중국어문화영상융합학", "중국어문화콘텐츠학", "IT콘텐츠학과", "IT영상콘텐츠학과",
				"디지털문화콘텐츠학", "영상문화학", "디지털영상문화콘텐츠학", "수리금융학", "금융공학",
				"응용통계학", "빅데이터융합학", "경제학", "경제금융학", "국제경제학", "동아시아통상학",
				"글로벌비즈니스학부", "글로벌비즈니스학", "e-경영학", "경영학", "신학", "신학부", "기독교교육학",
				"자유전공학부", "K-문화예술학", "글로벌인재학", "글로벌인재학부", "국제관계학부")) {
			assertThat(names.findMentionedIn(name + " 졸업학점 알려줘")).as(name).containsExactly(name);
		}
		assertThat(names.findMentionedIn("2021학번 IT경영학과 졸업학점")).containsExactly("IT경영학");
		assertThat(names.findMentionedIn("2021학번 독일어문화학과 졸업학점")).containsExactly("독일어문화학");
		assertThat(names.findMentionedIn("문화경영학과 졸업학점")).isEmpty();
		var resolver = new QueryFilterResolver(names);
		assertThat(resolver.resolve("21학번 IT경영학 졸업학점",
				new QueryFilters("IT경영학과", 2021, null, List.of(), null)).department()).isEqualTo("IT경영학");
		assertThat(names.canonicalize("문화경영학과")).isEqualTo("문화경영학과");
	}

	@Test
	void keepsConfiguredStudentAliasesAndDoesNotMatchOrdinaryWords() {
		var names = dictionary();
		assertThat(names.findMentionedIn("사복23학번")).containsExactly("사회복지학");
		assertThat(names.findMentionedIn("21학번컴공졸업학점")).containsExactly("컴퓨터공학부");
		assertThat(names.findMentionedIn("AI SW 졸업학점")).containsExactly("AI·SW계열");
		assertThat(names.findMentionedIn("24학번 데이터사이언스의 전공학점")).containsExactly("AI·SW계열");
		for (String question : List.of("휴학 신청 방법", "교내 장학금", "한국사회에서", "철학적인 질문", "신학기 일정")) {
			assertThat(names.findMentionedIn(question)).as(question).isEmpty();
		}
	}

	@TestFactory
	List<DynamicTest> preservesExistingEvaluationConditionsWithoutModelCalls() throws IOException {
		var resolver = new QueryFilterResolver(dictionary());
		var properties = new RetrievalProperties(5, 0.0, List.of(), List.of());
		var embedding = new QueryEmbeddingClient(texts -> {
			throw new AssertionError("Condition checks must not call embeddings");
		});
		VectorSearchStore store = (criteria, vector, topK, minScore) -> {
			throw new AssertionError("Condition checks must not search the database");
		};
		GroundedAnswerGenerator generator = (question, context) -> {
			throw new AssertionError("Condition checks must not generate answers");
		};
		var retrieval = new RetrievalService(resolver, embedding, store, properties);
		var service = new ChatService(resolver, new ClarificationPolicy(), retrieval,
				generator, new CitationValidator(), properties, Clock.systemUTC());
		var loader = new EvaluationDatasetLoader();
		List<DynamicTest> tests = new ArrayList<>();
		try (var paths = Files.list(Path.of("src/evaluation/resources"))) {
			for (Path path : paths.filter(file -> file.getFileName().toString().matches("hsu-rag-.*\\.yaml")).sorted().toList()) {
				var dataset = loader.load(Files.readAllBytes(path));
				for (var example : dataset.cases()) {
					if (example.expectedCriteria() == null && example.expectedStatus() != OutcomeStatus.FILTER_CONFLICT) continue;
					tests.add(dynamicTest(path.getFileName() + "/" + example.id(), () -> {
						if (example.expectedStatus() == OutcomeStatus.FILTER_CONFLICT) {
							assertThatThrownBy(() -> service.prepare(example.question(), example.filters().toQueryFilters(), null))
									.isInstanceOf(QueryFilterConflictException.class);
						} else {
							var prepared = service.prepare(example.question(), example.filters().toQueryFilters(), null);
							for (String turn : example.turns()) {
								assertThat(prepared.needsClarification()).as("Follow-up must continue a clarification").isTrue();
								var criteria = prepared.criteria();
								var previous = new QueryFilters(criteria.department(), criteria.admissionYear(), criteria.academicYear(),
										criteria.documentTypes(), null);
								prepared = service.prepare(turn, QueryFilters.empty(), new FollowUp(prepared.originalQuestion(), previous));
							}
							assertThat(example.expectedCriteria().matches(prepared.criteria()))
									.as("expected %s, got %s", example.expectedCriteria(), prepared.criteria()).isTrue();
						}
					}));
				}
			}
		}
		assertThat(tests).as("Existing evaluation conditions must be exercised").isNotEmpty();
		return tests;
	}
}
