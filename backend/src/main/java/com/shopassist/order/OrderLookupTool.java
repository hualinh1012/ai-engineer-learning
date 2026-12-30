package com.shopassist.order;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

/**
 * Reads one order. It does not check whose order it is: anyone who knows a number can ask.
 * That is acceptable only because the orders are made up. Day 12 adds the check.
 */
@Component
public class OrderLookupTool {

    private final OrderStore orders;

    public OrderLookupTool(OrderStore orders) {
        this.orders = orders;
    }

    /** Spring AI builds the JSON schema from this signature. The model reads both descriptions. */
    @Tool(name = "look_up_order", description = "Returns the product, price, status and dates of one order. "
            + "Use it whenever the customer gives an order number. Do not call it without one.")
    public Map<String, Object> lookUpOrder(
            @ToolParam(description = "The digits of the order number, for example 1234") String orderNumber) {
        var number = orderNumber == null ? "" : orderNumber.strip().replaceFirst("^#\\s*", "");
        if (number.isEmpty()) {
            return Map.of("error", "orderNumber is missing. Ask the customer for it.");
        }
        return orders.find(number)
                .map(OrderLookupTool::describe)
                .orElseGet(() -> Map.of("error", "There is no order with number " + number));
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
