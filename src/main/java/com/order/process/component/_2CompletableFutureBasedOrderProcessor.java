package com.order.process.component;

import com.order.process.dto.InventoryResult;
import com.order.process.dto.OrderSummary;
import com.order.process.dto.PaymentResult;
import com.order.process.dto.ShippingResult;
import com.order.process.entity.Order;
import com.order.process.repository.OrderRepository;
import com.order.process.service.InventoryService;
import com.order.process.service.PaymentService;
import com.order.process.service.ShippingService;
import com.order.process.util.GetSafeOrderProcessing;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

public class _2CompletableFutureBasedOrderProcessor {

    private final Executor executor;

    public _2CompletableFutureBasedOrderProcessor(Executor executor) {
        this.executor = executor;
    }

    public OrderSummary process(String orderId) {

        OrderSummary orderSummary = new OrderSummary();
        OrderRepository orderRepository = new OrderRepository();
        InventoryService inventoryService = new InventoryService();
        PaymentService paymentService = new PaymentService();
        ShippingService shippingService = new ShippingService();
        GetSafeOrderProcessing getSafeOrderProcessing = new GetSafeOrderProcessing();

        CompletableFuture<Order> orderCompletableFuture = CompletableFuture.supplyAsync(() -> {
            try {
                return orderRepository.findById(orderId);
            } catch (InterruptedException e) {
                throw new CompletionException(e); // CompletableFuture chains need unchecked exceptions
            }
        }, executor);

        // thenCompose: once we HAVE the order, kick off the 3 parallel async calls.
        CompletableFuture<Void> orderPipeline = orderCompletableFuture.thenCompose(order -> {

            CompletableFuture<InventoryResult> inventoryResultCompletableFuture = CompletableFuture.supplyAsync(() -> inventoryService.checkStockUnchecked(order), executor)
                    .exceptionally(ex -> {
                        orderSummary.getErrors().add("Inventory failed: " + getSafeOrderProcessing.rootMessage(ex));
                        return null; // fallback value so the chain keeps going
                    });

            CompletableFuture<PaymentResult> paymentResultCompletableFuture = CompletableFuture.supplyAsync(() -> paymentService.chargeUnchecked(order), executor)
                    .exceptionally(ex -> {
                        orderSummary.getErrors().add("Inventory failed: " + getSafeOrderProcessing.rootMessage(ex));
                        return null; // fallback value so the chain keeps going
                    });

            CompletableFuture<ShippingResult> shippingResultCompletableFuture = CompletableFuture.supplyAsync(() -> shippingService.estimateUnchecked(order), executor)
                    .exceptionally(ex -> {
                        orderSummary.getErrors().add("Inventory failed: " + getSafeOrderProcessing.rootMessage(ex));
                        return null; // fallback value so the chain keeps going
                    });

            // allOf waits for all 3 - none of them will throw past this point
            // because we already handled failures with exceptionally() above.
            return CompletableFuture.allOf(inventoryResultCompletableFuture,
                            paymentResultCompletableFuture,
                            shippingResultCompletableFuture)
                    .thenRun(() -> {
                        InventoryResult inventoryResult = inventoryResultCompletableFuture.join();
                        PaymentResult paymentResult = paymentResultCompletableFuture.join();
                        ShippingResult shippingResult = shippingResultCompletableFuture.join();

                        orderSummary.setOrderId(orderId);
                        orderSummary.setInventory(inventoryResult);
                        orderSummary.setPayment(paymentResult);
                        orderSummary.setShipping(shippingResult);
                    });

        });

        try {
            orderPipeline.get(5, TimeUnit.SECONDS);
        } catch (Exception e) {
            orderSummary.getErrors().add("Order pipeline failed: " + getSafeOrderProcessing.rootMessage(e));
        }

        return orderSummary;
    }
}
