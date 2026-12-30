package com.shopassist.order;

import java.math.BigDecimal;
import java.time.LocalDate;

/** {@code deliveredOn} is null until the parcel arrives. */
public record Order(
        String number, String product, Status status, BigDecimal priceUsd, LocalDate orderedOn, LocalDate deliveredOn) {

    public enum Status {
        PROCESSING, SHIPPED, DELIVERED
    }
}
