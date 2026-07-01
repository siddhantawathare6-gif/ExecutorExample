package com.order.process.component;

import com.order.process.dto.OrderSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;


// ========================================================================
//    //  Batch processing MANY orders at once
//    //
//    //   - invokeAll(tasks): submits a whole list of Callables and BLOCKS until
//    //     ALL of them are done (or the optional timeout expires). Good when
//    //     you need every result before continuing, e.g. a nightly batch job.
//    //   - ExecutorCompletionService: submits tasks the same way, but lets you
//    //     pull results out in the ORDER THEY FINISH (not the order you
//    //     submitted them). Great for "show results to the user as they come
//    //     in" or "process whichever finishes first".
//    // ========================================================================


public class _3ProcessManyOrders_invokeAll {

    private static final Logger log = LoggerFactory.getLogger(_3ProcessManyOrders_invokeAll.class);

    private final ExecutorService executorService;

    public _3ProcessManyOrders_invokeAll(ExecutorService executorService) {
        this.executorService = executorService;
    }

    public List<OrderSummary> getOrderSummary(ExecutorService executorService, List<String> orderIds) throws InterruptedException {
        _1FutureCallableBasedOrderProcessor orderProcessor = new _1FutureCallableBasedOrderProcessor(executorService);

        // Each "task" here is itself a mini orchestration of 4 calls (see processor.process).
        List<Callable<OrderSummary>> tasks = new ArrayList<>();
        for (String task : orderIds) {
            tasks.add(() -> orderProcessor.process(task));
        }

        // Blocks until every order is fully processed (success or failure - process()
        // never throws, it records errors inside OrderSummary instead).
        List<Future<OrderSummary>> futures = executorService.invokeAll(tasks, 10, TimeUnit.SECONDS);

        List<OrderSummary> result = new ArrayList<>();
        for (Future<OrderSummary> f : futures) {
            try {
                result.add(f.get());
            } catch (ExecutionException e) {
                log.info("Unexpected failure processing an order: " + e.getCause());
            }
        }
        return result;
    }
}
