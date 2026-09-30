package com.hanshin.hsu_guide.chat.application;

import com.hanshin.hsu_guide.ai.chat.SpringAiGroundedAnswerGenerator;
import com.hanshin.hsu_guide.chat.prompt.GroundedAnswerPromptBuilder;
import com.hanshin.hsu_guide.retrieval.QueryFilterResolver;
import com.hanshin.hsu_guide.retrieval.RetrievalProperties;
import com.hanshin.hsu_guide.retrieval.RetrievalService;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.ObjectMapper;

import java.time.Clock;
import java.time.ZoneId;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ChatProperties.class)
public class ChatConfiguration {

	@Bean
	GroundedAnswerPromptBuilder groundedAnswerPromptBuilder(ObjectMapper objectMapper) {
		return new GroundedAnswerPromptBuilder(objectMapper);
	}

	@Bean
	GroundedAnswerGenerator groundedAnswerGenerator(
			ChatModel chatModel,
			GroundedAnswerPromptBuilder promptBuilder,
			ObjectMapper objectMapper,
			ChatProperties properties) {
		return new SpringAiGroundedAnswerGenerator(
				chatModel,
				promptBuilder,
				objectMapper,
				properties.maxCompletionTokens());
	}

	@Bean
	ClarificationPolicy clarificationPolicy() {
		return new ClarificationPolicy();
	}

	@Bean
	CitationValidator citationValidator() {
		return new CitationValidator();
	}

	@Bean
	Clock hsuClock() {
		return Clock.system(ZoneId.of("Asia/Seoul"));
	}

	@Bean
	ChatService chatService(
			QueryFilterResolver filterResolver,
			ClarificationPolicy clarificationPolicy,
			RetrievalService retrievalService,
			GroundedAnswerGenerator answerGenerator,
			CitationValidator citationValidator,
			RetrievalProperties retrievalProperties,
			Clock hsuClock) {
		return new ChatService(
				filterResolver,
				clarificationPolicy,
				retrievalService,
				answerGenerator,
				citationValidator,
				retrievalProperties,
				hsuClock);
	}
}
