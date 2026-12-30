package com.shopassist.extract;

/** What a customer message means, in a form that ordinary Java code can use. */
public record SupportRequest(Intent intent, String orderNumber, String product, String summary) {

    public enum Intent {
        REFUND, ORDER_STATUS, PRODUCT_PROBLEM, POLICY_QUESTION, OTHER
    }
}
