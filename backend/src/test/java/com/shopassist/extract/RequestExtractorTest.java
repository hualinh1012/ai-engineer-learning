package com.shopassist.extract;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.shopassist.extract.SupportRequest.Intent;
import com.shopassist.llm.FakeModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class RequestExtractorTest {

    private static final String MESSAGE = "My X200 headphones from order #8841 stopped charging. I want my money back.";
    private static final String GOOD = """
            {"intent":"REFUND","orderNumber":"8841","product":"X200 headphones","summary":"Stopped charging"}""";

    @Test
    void turnsAMessageIntoATypedRecord() throws Exception {
        try (var model = FakeModel.answering(GOOD)) {
            var extraction = extract(model, MESSAGE);

            assertEquals(new SupportRequest(Intent.REFUND, "8841", "X200 headphones", "Stopped charging"),
                    extraction.request());
            assertEquals(1, extraction.attempts());
        }
    }

    @Test
    void asksTheModelForOurSchemaAtTemperatureZero() throws Exception {
        try (var model = FakeModel.answering(GOOD)) {
            extract(model, MESSAGE);

            assertTrue(model.receivedBody.contains("\"type\":\"json_schema\""), model.receivedBody);
            assertTrue(model.receivedBody.contains("\"PRODUCT_PROBLEM\""), model.receivedBody);
            // Without null the model has to invent an order number.
            assertEquals(3, model.receivedBody.split("\\[\"string\",\"null\"\\]", -1).length, model.receivedBody);
            assertTrue(model.receivedBody.contains("\"required\":[\"intent\",\"orderNumber\",\"product\",\"summary\"]"),
                    model.receivedBody);
            assertTrue(model.receivedBody.contains("\"temperature\":0.0"), model.receivedBody);
            assertTrue(model.receivedBody.contains("\"max_tokens\":800"), model.receivedBody);
            assertTrue(model.receivedBody.contains("\"reasoning_effort\":\"none\""), model.receivedBody);
        }
    }

    @Test
    void cleansUpHarmlessDifferences() throws Exception {
        try (var model = FakeModel.answering("""
                {"intent":"REFUND","orderNumber":" #8841 ","product":"","summary":"Stopped charging"}""")) {
            var request = extract(model, MESSAGE).request();

            assertEquals("8841", request.orderNumber());
            assertNull(request.product());
        }
    }

    @Test
    void tellsTheModelWhatWasWrongAndTriesAgain() throws Exception {
        try (var model = FakeModel.answering("Sure! Here is the JSON:", GOOD)) {
            var extraction = extract(model, MESSAGE);

            assertEquals("8841", extraction.request().orderNumber());
            assertEquals(2, extraction.attempts());
            assertEquals(20, extraction.promptTokens());
            assertEquals(8, extraction.completionTokens());
            var retry = model.receivedBodies.get(1);
            assertTrue(retry.contains("Sure! Here is the JSON:"), retry);
            assertTrue(retry.contains("not valid JSON"), retry);
        }
    }

    @Test
    void rejectsAnIntentThatWeDoNotKnow() throws Exception {
        assertRejected("""
                {"intent":"COMPLAINT","orderNumber":null,"product":null,"summary":"Stopped charging"}""");
    }

    @Test
    void rejectsAMissingIntent() throws Exception {
        assertRejected("""
                {"orderNumber":null,"product":null,"summary":"Stopped charging"}""");
    }

    @Test
    void rejectsAMissingSummary() throws Exception {
        assertRejected("""
                {"intent":"REFUND","orderNumber":null,"product":null,"summary":" "}""");
    }

    @Test
    void rejectsJsonNull() throws Exception {
        assertRejected("null");
    }

    @Test
    void rejectsAnOrderNumberThatTheCustomerNeverWrote() throws Exception {
        assertRejected("""
                {"intent":"REFUND","orderNumber":"12345","product":null,"summary":"Stopped charging"}""");
    }

    @Test
    void rejectsOnlyAPartOfTheOrderNumber() throws Exception {
        assertRejected("""
                {"intent":"REFUND","orderNumber":"884","product":null,"summary":"Stopped charging"}""");
    }

    @Test
    void doesNotRetryAnAnswerThatHitTheTokenLimit() throws Exception {
        try (var model = FakeModel.finishing("length", "{\"intent\":\"REF")) {
            assertThrows(ExtractionException.class, () -> extract(model, MESSAGE));

            assertEquals(1, model.receivedBodies.size());
        }
    }

    private static void assertRejected(String answer) throws Exception {
        try (var model = FakeModel.answering(answer)) {
            assertThrows(ExtractionException.class, () -> extract(model, MESSAGE));

            assertEquals(2, model.receivedBodies.size(), "one try and one retry");
        }
    }

    private static Extraction extract(FakeModel model, String message) {
        return new RequestExtractor(model.chatClient()).extract(message);
    }
}
