package com.shopassist.llm;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import okhttp3.Call;
import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;
import org.springframework.ai.openai.http.okhttp.SpringAiOpenAiHttpClient;
import org.springframework.stereotype.Component;

/**
 * Hangs up on the model. Cancelling the {@code Flux} is not enough: the OpenAI client then waits for a
 * lock that its reading thread almost always holds, so the model keeps generating. Cancelling the HTTP
 * call needs no lock.
 */
@Component
public class ModelCalls implements OpenAiHttpClientBuilderCustomizer {

    /** Tells us which answer an HTTP call belongs to. It never leaves this application. */
    public static final String ANSWER_ID = "X-ShopAssist-Answer-Id";

    private final Map<String, Call> calls = new ConcurrentHashMap<>();

    @Override
    public void customize(SpringAiOpenAiHttpClient.Builder builder) {
        builder.interceptor(chain -> {
            var request = chain.request();
            var answerId = request.header(ANSWER_ID);
            if (answerId == null) {
                return chain.proceed(request);
            }
            // An answer with tools makes several calls, one after the other. The latest one counts.
            calls.put(answerId, chain.call());
            return chain.proceed(request.newBuilder().removeHeader(ANSWER_ID).build());
        });
    }

    /** Always call this at the end of an answer. It does nothing to a call that is already finished. */
    public void hangUp(String answerId) {
        var call = calls.remove(answerId);
        if (call != null) {
            call.cancel();
        }
    }
}
