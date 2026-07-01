package com.order.process.repository;

import com.order.process.entity.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

//@Repository
public class OrderRepository {
    private static final Logger log = LoggerFactory.getLogger(OrderRepository.class);

    public Order findById(String orderId) throws InterruptedException {
        log.info("DB: fetching order " + orderId);
        Thread.sleep(300); // simulate DB round-trip
        return new Order(orderId, "PROD-101", 2, 199.98);
    }
}
