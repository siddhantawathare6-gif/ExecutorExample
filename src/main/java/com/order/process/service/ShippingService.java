package com.order.process.service;

import com.order.process.dto.ShippingResult;
import com.order.process.entity.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletionException;

//@Service
public class ShippingService {

    private static final Logger log = LoggerFactory.getLogger(ShippingService.class);


    public ShippingResult estimate(Order order) throws InterruptedException {
        log.info("Shipping service: calculating delivery for " + order.getOrderId());
        Thread.sleep(400);
        return new ShippingResult("3-5 business days", 9.99);
    }

    public ShippingResult estimateUnchecked(Order order) {
        try {
            return estimate(order);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CompletionException(e);
        }
    }

}
