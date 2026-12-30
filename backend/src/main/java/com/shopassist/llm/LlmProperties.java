package com.shopassist.llm;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("llm")
public record LlmProperties(
        String baseUrl,
        String apiKey,
        String model,
        String reasoningEffort,
        Duration timeout,
        Duration idleTimeout) {
}
