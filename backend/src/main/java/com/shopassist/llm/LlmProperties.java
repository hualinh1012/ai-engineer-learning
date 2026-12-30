package com.shopassist.llm;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** The settings that Spring AI does not have. The others are under "spring.ai". */
@ConfigurationProperties("llm")
public record LlmProperties(Duration timeout, Duration idleTimeout) {
}
