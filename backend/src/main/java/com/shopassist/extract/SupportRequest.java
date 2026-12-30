package com.shopassist.extract;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What a customer message means, in a form that ordinary Java code can use.
 * The JSON schema comes from this record. {@code nullable} lets the model say "not given".
 * With {@code @Nullable} it could only leave the field out, and it invented a number instead.
 */
public record SupportRequest(
        Intent intent,
        @Schema(nullable = true) String orderNumber,
        @Schema(nullable = true) String product,
        String summary) {

    public enum Intent {
        REFUND, ORDER_STATUS, PRODUCT_PROBLEM, POLICY_QUESTION, OTHER
    }
}
