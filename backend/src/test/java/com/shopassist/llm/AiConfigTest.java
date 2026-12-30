package com.shopassist.llm;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

import com.shopassist.ShopAssistApplication;

/** Checks what our settings put on the wire. */
class AiConfigTest {

    @Test
    void sendsOurSettings() throws Exception {
        try (var model = FakeModel.answering("Hello")) {
            model.chatClient().build().prompt("Hi").call().content();

            var body = model.receivedBody;
            assertTrue(body.contains("\"model\":\"fake-model\""), body);
            assertTrue(body.contains("\"max_tokens\":800"), body);
            assertTrue(body.contains("\"reasoning_effort\":\"none\""), body);
        }
    }

    @Test
    void leavesOutReasoningEffortWhenItIsBlank() throws Exception {
        try (var model = FakeModel.answering("Hello");
                var app = new SpringApplicationBuilder(ShopAssistApplication.class)
                        .web(WebApplicationType.NONE)
                        .run("--LLM_BASE_URL=" + FakeModel.baseUrl(), "--LLM_REASONING_EFFORT=")) {
            app.getBean(ChatClient.Builder.class).build().prompt("Hi").call().content();

            assertFalse(model.receivedBody.contains("reasoning_effort"), model.receivedBody);
        }
    }
}
