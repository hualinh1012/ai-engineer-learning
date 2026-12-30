package com.shopassist.order;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class OrderLookupToolTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void findsAnOrderAndCountsTheDaysForTheModel() {
        var result = run("{\"orderNumber\":\"8841\"}");

        assertEquals("X200 headphones", result.path("product").asString());
        assertEquals("DELIVERED", result.path("status").asString());
        assertEquals(35, result.path("daysSinceDelivery").asInt());
    }

    @Test
    void acceptsTheNumberInTheFormsThatModelsUse() {
        assertEquals("8841", run("{\"orderNumber\":8841}").path("orderNumber").asString());
        assertEquals("8841", run("{\"orderNumber\":\" #8841 \"}").path("orderNumber").asString());
    }

    @Test
    void saysNothingAboutDeliveryWhenTheOrderIsStillOnItsWay() {
        var result = run("{\"orderNumber\":\"9002\"}");

        assertEquals("SHIPPED", result.path("status").asString());
        assertTrue(result.path("daysSinceDelivery").isMissingNode());
    }

    @Test
    void explainsThatAnOrderDoesNotExist() {
        assertTrue(run("{\"orderNumber\":\"12345\"}").path("error").asString().contains("12345"));
    }

    @Test
    void explainsThatTheOrderNumberIsMissing() {
        assertTrue(run("{}").path("error").asString().contains("orderNumber"));
    }

    private static JsonNode run(String arguments) {
        var result = new OrderLookupTool(new OrderStore()).run(JSON.readTree(arguments));
        return JSON.readTree(JSON.writeValueAsString(result));
    }
}
