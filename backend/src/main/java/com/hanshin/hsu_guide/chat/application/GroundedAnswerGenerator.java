package com.hanshin.hsu_guide.chat.application;

public interface GroundedAnswerGenerator {

	AnswerDraft generate(String question, GroundedContext context);

	default GeneratedAnswer generateMeasured(String question, GroundedContext context) {
		long started = System.nanoTime();
		AnswerDraft draft = generate(question, context);
		return new GeneratedAnswer(draft, (System.nanoTime() - started) / 1_000_000, null, null);
	}
}
