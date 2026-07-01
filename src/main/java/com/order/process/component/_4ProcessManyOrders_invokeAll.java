package com.order.process.component;

import com.order.process.dto.OrderSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.*;

public class _4ProcessManyOrders_invokeAll {

    private static final Logger log = LoggerFactory.getLogger(_4ProcessManyOrders_invokeAll.class);

    private final ExecutorService executorService ;
    public _4ProcessManyOrders_invokeAll(ExecutorService executorService) {
        this.executorService = executorService;
    }


    public void getOrderSummary(ExecutorService executorService, List<String> orderIds) throws InterruptedException {
        _1FutureCallableBasedOrderProcessor orderProcessor = new _1FutureCallableBasedOrderProcessor(executorService);
        CompletionService<OrderSummary> summaryCompletionService = new ExecutorCompletionService<>(executorService);

        for (String task : orderIds) {
            summaryCompletionService.submit(() -> orderProcessor.process(task));
        }

        // take() blocks until THE NEXT task to finish is ready - we print results
        // as soon as each order is done, instead of waiting for the slowest one.
        for (String task : orderIds) {
            try {
                Future<OrderSummary> finished = summaryCompletionService.take();
                log.info("Order finished (in completion order): " + finished.get());
            } catch (ExecutionException e) {
                log.info("Order processing threw: " + e.getCause());
            }
        }
    }
}
