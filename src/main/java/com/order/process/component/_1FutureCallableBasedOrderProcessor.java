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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;


// ========================================================================
//   APPROACH A: Future + Callable  (java.util.concurrent basics)
//
//   - executor.submit(Callable<T>) returns a Future<T> IMMEDIATELY,
//     it does NOT block. The task runs on a pool thread in the background.
//   - future.get() is the BLOCKING call that waits for the result.
//   - future.get(timeout, unit) is the same but with a timeout, so one
//     slow downstream service can't hang your whole request forever.
//   - A failing task does not throw at submit() time - it throws when you
//     call get(), wrapped in an ExecutionException. e.getCause() is the
//     real exception your task threw.
// ========================================================================


//@Component
public class _1FutureCallableBasedOrderProcessor {

    private final ExecutorService executorService;

    public _1FutureCallableBasedOrderProcessor(ExecutorService executorService) {
        this.executorService = executorService;
    }

    public OrderSummary process(String orderId) {
        OrderSummary orderSummary = new OrderSummary();
        OrderRepository orderRepository = new OrderRepository();
        InventoryService inventoryService = new InventoryService();
        PaymentService paymentService = new PaymentService();
        ShippingService shippingService = new ShippingService();
        GetSafeOrderProcessing getSafeOrderProcessing = new GetSafeOrderProcessing();
        try {
            // Step 1: must happen first, the other 3 calls need the Order object.
            Order order = orderRepository.findById(orderId);

            // Step 2: fire all 3 independent calls at once. Each submit() returns
            // instantly - by the time we reach the next line, all 3 tasks are
            // already running concurrently on different pool threads.
            Future<InventoryResult> inventoryResultFuture = executorService.submit(() -> inventoryService.checkStock(order));
            Future<PaymentResult> paymentResultFuture = executorService.submit(() -> paymentService.charge(order));
            Future<ShippingResult> shippingResultFuture = executorService.submit(() -> shippingService.estimate(order));

            // Step 3: collect results. Each get() is wrapped in ITS OWN try/catch
            // so that one failure doesn't stop us from reading the other two results.
            InventoryResult inventory = getSafeOrderProcessing.safeGet(inventoryResultFuture, "Inventory", orderSummary.getErrors());
            PaymentResult payment = getSafeOrderProcessing.safeGet(paymentResultFuture, "Payment",
                    orderSummary.getErrors());
            ShippingResult shipping = getSafeOrderProcessing.safeGet(shippingResultFuture, "Shipping",
                    orderSummary.getErrors());

            orderSummary.setOrderId(orderId);
            orderSummary.setInventory(inventory);
            orderSummary.setPayment(payment);
            orderSummary.setShipping(shipping);


        } catch (InterruptedException e) {
            // Always restore the interrupt flag instead of swallowing it -
            // this lets calling code / thread pools know a shutdown was requested.
            Thread.currentThread().interrupt();
            orderSummary.getErrors().add("Order DB lookup was interrupted");
        }
        return orderSummary;
    }

}
