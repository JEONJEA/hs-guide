package com.hanshin.hsu_guide.chat.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "hsu.chat")
public record ChatProperties(@Min(100) @Max(4_000) int maxCompletionTokens) {
}
