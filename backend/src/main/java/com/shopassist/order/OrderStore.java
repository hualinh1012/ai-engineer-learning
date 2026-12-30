package com.shopassist.order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;

/** Made-up orders in memory. The dates move along with today, so the examples stay true. */
@Component
public class OrderStore {

    private final List<Order> orders;

    public OrderStore() {
        var today = LocalDate.now();
        orders = List.of(
                new Order("8841", "X200 headphones", Order.Status.DELIVERED,
                        new BigDecimal("129.00"), today.minusDays(39), today.minusDays(35)),
                new Order("9002", "USB-C charger 65 W", Order.Status.SHIPPED,
                        new BigDecimal("39.90"), today.minusDays(2), null),
                new Order("9107", "Mechanical keyboard K7", Order.Status.PROCESSING,
                        new BigDecimal("89.00"), today, null));
    }

    public Optional<Order> find(String number) {
        return orders.stream().filter(order -> order.number().equals(number)).findFirst();
    }
}
