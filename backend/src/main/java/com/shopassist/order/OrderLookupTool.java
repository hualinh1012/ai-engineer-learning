package com.shopassist.order;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.shopassist.tool.Tool;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Reads one order. It does not check whose order it is: anyone who knows a number can ask.
 * That is acceptable only because the orders are made up. Day 12 adds the check.
 */
@Component
public class OrderLookupTool implements Tool {

    private final OrderStore orders;

    public OrderLookupTool(OrderStore orders) {
        this.orders = orders;
    }

    @Override
    public String name() {
        return "look_up_order";
    }

    @Override
    public String description() {
        return "Returns the product, price, status and dates of one order. "
                + "Use it whenever the customer gives an order number. Do not call it without one.";
    }

    @Override
    public Map<String, Object> parameters() {
        return Map.of(
                "type", "object",
                "properties", Map.of("orderNumber", Map.of(
                        "type", "string",
                        "description", "The digits of the order number, for example 1234")),
                "required", List.of("orderNumber"));
    }

    @Override
    public Object run(JsonNode arguments) {
        var number = arguments.path("orderNumber").asString("").strip().replaceFirst("^#\\s*", "");
        if (number.isEmpty()) {
            return Map.of("error", "orderNumber is missing. Ask the customer for it.");
        }
        var order = orders.find(number);
        if (order.isEmpty()) {
            return Map.of("error", "There is no order with number " + number);
        }
        return describe(order.get());
    }

    private static Map<String, Object> describe(Order order) {
        var result = new LinkedHashMap<String, Object>();
        result.put("orderNumber", order.number());
        result.put("product", order.product());
        result.put("status", order.status());
        result.put("priceUsd", order.priceUsd());
        result.put("orderedOn", order.orderedOn().toString());
        if (order.deliveredOn() != null) {
            result.put("deliveredOn", order.deliveredOn().toString());
            // The model does not know today's date and is bad at arithmetic, so we count.
            result.put("daysSinceDelivery", ChronoUnit.DAYS.between(order.deliveredOn(), LocalDate.now()));
        }
        return result;
    }
}
