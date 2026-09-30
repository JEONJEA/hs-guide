package com.hanshin.hsu_guide.chat.application;

public interface GroundedAnswerGenerator {

	AnswerDraft generate(String question, GroundedContext context);
}
