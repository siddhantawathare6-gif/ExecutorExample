package com.order.process.service;

import com.order.process.dto.InventoryResult;
import com.order.process.entity.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletionException;

//@Service
public class InventoryService {

    private static final Logger log = LoggerFactory.getLogger(InventoryService.class);

    public InventoryResult checkStock(Order order) throws InterruptedException {
        log.info("Inventory service: checking stock for " + order.getProductId());
        Thread.sleep(500);
        if (Math.random() < 0.2) throw new RuntimeException("Inventory service timed out");
        return new InventoryResult(true, 48);
    }

    public InventoryResult checkStockUnchecked(Order order) {
        try {
            return checkStock(order);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CompletionException(e);
        }
    }

}
