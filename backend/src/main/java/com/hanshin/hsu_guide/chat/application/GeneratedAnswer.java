package com.hanshin.hsu_guide.chat.application;

/** Provider usage is optional; null means unavailable, never zero. */
public record GeneratedAnswer(AnswerDraft draft, long millis, Integer inputTokens, Integer outputTokens) {}
