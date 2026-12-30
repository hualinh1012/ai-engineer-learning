package com.shopassist.extract;

/** The result, and what it cost over all attempts. */
public record Extraction(SupportRequest request, int attempts, int promptTokens, int completionTokens) {
}
