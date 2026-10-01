package com.hanshin.hsu_guide.ai.chat;

import com.hanshin.hsu_guide.chat.application.AnswerDraft;
import com.hanshin.hsu_guide.chat.application.AnswerGenerationUnavailableException;
import com.hanshin.hsu_guide.chat.application.GroundedAnswerGenerator;
import com.hanshin.hsu_guide.chat.application.GroundedContext;
import com.hanshin.hsu_guide.chat.application.GeneratedAnswer;
import com.hanshin.hsu_guide.chat.application.InvalidAnswerDraftException;
import com.hanshin.hsu_guide.chat.prompt.AnswerPrompt;
import com.hanshin.hsu_guide.chat.prompt.GroundedAnswerPromptBuilder;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

public final class SpringAiGroundedAnswerGenerator implements GroundedAnswerGenerator {

	private final ChatModel chatModel;
	private final GroundedAnswerPromptBuilder promptBuilder;
	private final ObjectMapper objectMapper;
	private final OpenAiChatOptions options;

	public SpringAiGroundedAnswerGenerator(
			ChatModel chatModel,
			GroundedAnswerPromptBuilder promptBuilder,
			ObjectMapper objectMapper,
			int maxCompletionTokens) {
		this.chatModel = chatModel;
		this.promptBuilder = promptBuilder;
		this.objectMapper = objectMapper;
		BeanOutputConverter<AnswerDraft> converter = new BeanOutputConverter<>(AnswerDraft.class);
		OpenAiChatModel.ResponseFormat responseFormat = OpenAiChatModel.ResponseFormat.builder()
				.type(OpenAiChatModel.ResponseFormat.Type.JSON_SCHEMA)
				.jsonSchema(converter.getJsonSchema())
				.strict(true)
				.build();
		this.options = OpenAiChatOptions.builder()
				.responseFormat(responseFormat)
				.maxCompletionTokens(maxCompletionTokens)
				.build();
	}

	@Override
	public AnswerDraft generate(String question, GroundedContext context) {
		return generateMeasured(question, context).draft();
	}

	@Override
	public GeneratedAnswer generateMeasured(String question, GroundedContext context) {
		AnswerPrompt answerPrompt = promptBuilder.build(question, context);
		Prompt prompt = new Prompt(
				List.of(
						new SystemMessage(answerPrompt.systemMessage()),
						new UserMessage(answerPrompt.userMessage())),
				options);

		ChatResponse response;
		long started = System.nanoTime();
		try {
			response = chatModel.call(prompt);
		}
		catch (RuntimeException exception) {
			throw new AnswerGenerationUnavailableException(exception);
		}
		if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
			throw new InvalidAnswerDraftException();
		}
		String content = response.getResult().getOutput().getText();
		if (content == null || content.isBlank()) {
			throw new InvalidAnswerDraftException();
		}
		try {
			var usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
			var result = new GeneratedAnswer(objectMapper.readValue(content, AnswerDraft.class),
					(System.nanoTime() - started) / 1_000_000,
					usage == null ? null : usage.getPromptTokens(), usage == null ? null : usage.getCompletionTokens());
			org.slf4j.LoggerFactory.getLogger(getClass()).info(
					"Answer generation; traceId={}, millis={}, inputTokens={}, outputTokens={}",
					org.slf4j.MDC.get("traceId"), result.millis(), result.inputTokens(), result.outputTokens());
			return result;
		}
		catch (JacksonException exception) {
			throw new InvalidAnswerDraftException(exception);
		}
	}
}
