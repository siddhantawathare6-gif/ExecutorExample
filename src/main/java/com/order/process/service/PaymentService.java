package com.order.process.service;

import com.order.process.dto.PaymentResult;
import com.order.process.entity.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.CompletionException;

//@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);


    public PaymentResult charge(Order order) throws InterruptedException {
        log.info("Payment service: charging $" + order.getAmount());
        Thread.sleep(700);
        if (Math.random() < 0.2) throw new RuntimeException("Card declined");
        return new PaymentResult(UUID.randomUUID().toString());
    }

    public PaymentResult chargeUnchecked(Order order) {
        try {
            return charge(order);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CompletionException(e);
        }
    }

}
