package com.shopassist.llm;

import org.springframework.ai.model.openai.autoconfigure.OpenAiChatProperties;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class AiConfig {

    /** A blank reasoning effort would be sent as it is, and some providers reject the field. */
    @Bean
    static BeanPostProcessor leaveOutBlankReasoningEffort() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String name) {
                if (bean instanceof OpenAiChatProperties chat
                        && chat.getReasoningEffort() != null && chat.getReasoningEffort().isBlank()) {
                    chat.setReasoningEffort(null);
                }
                return bean;
            }
        };
    }
}
