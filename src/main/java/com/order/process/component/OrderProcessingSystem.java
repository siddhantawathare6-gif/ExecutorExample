package com.order.process.component;

import java.util.*;
import java.util.concurrent.*;

/**
 * ============================================================================
 *  REAL-WORLD EXECUTOR FRAMEWORK EXAMPLE: E-COMMERCE ORDER PROCESSING SYSTEM
 * ============================================================================
 *
 *  SCENARIO:
 *  When a customer places an order, the backend has to:
 *    1) Fetch the order from the DB                (sequential - we need it first)
 *    2) Check inventory          )
 *    3) Charge payment           )  these 3 calls are INDEPENDENT of each other,
 *    4) Calculate shipping       )  so we run them in PARALLEL instead of one
 *                                   after another (this is the #1 real-world
 *                                   reason teams reach for ExecutorService).
 *    5) Combine all 3 results into one OrderSummary, even if one of the
 *       three calls fails (graceful degradation, not "all or nothing").
 *
 *  This file shows the SAME scenario solved 3 ways so you can compare them:
 *    A) Future + Callable + executor.submit()   (the classic / foundational way)
 *    B) CompletableFuture                       (the modern, composable way)
 *    C) ExecutorCompletionService + invokeAll    (batch processing many orders)
 *
 *  Run it top to bottom - the comments explain WHY each line exists, not just WHAT it does.
 * ============================================================================
 */
public class OrderProcessingSystem {

    // ========================================================================
    // 1. DOMAIN MODELS (just dummy data holders, nothing fancy)
    // ========================================================================

    static class Order {
        final String orderId;
        final String productId;
        final int quantity;
        final double amount;

        Order(String orderId, String productId, int quantity, double amount) {
            this.orderId = orderId;
            this.productId = productId;
            this.quantity = quantity;
            this.amount = amount;
        }
    }

    static class InventoryResult {
        final boolean available;
        final int stockLeft;
        InventoryResult(boolean available, int stockLeft) {
            this.available = available;
            this.stockLeft = stockLeft;
        }
        public String toString() { return "Inventory[available=" + available + ", stockLeft=" + stockLeft + "]"; }
    }

    static class PaymentResult {
        final String transactionId;
        PaymentResult(String transactionId) { this.transactionId = transactionId; }
        public String toString() { return "Payment[txnId=" + transactionId + "]"; }
    }

    static class ShippingResult {
        final String eta;
        final double cost;
        ShippingResult(String eta, double cost) { this.eta = eta; this.cost = cost; }
        public String toString() { return "Shipping[eta=" + eta + ", cost=" + cost + "]"; }
    }

    /** The final, combined result. Note errors is a list, not a single failure flag -
     *  one failed sub-call should NOT throw away the results of the other two. */
    static class OrderSummary {
        String orderId;
        InventoryResult inventory;
        PaymentResult payment;
        ShippingResult shipping;
        final List<String> errors = new ArrayList<>();

        public String toString() {
            return "\n  OrderSummary{orderId=" + orderId +
                    "\n    inventory=" + inventory +
                    "\n    payment=" + payment +
                    "\n    shipping=" + shipping +
                    "\n    errors=" + errors + "\n  }";
        }
    }

    // ========================================================================
    // 2. MOCK "DB" AND "EXTERNAL SERVICES"
    //    Thread.sleep() stands in for real network/DB latency.
    //    Each one randomly fails sometimes -> this is what forces us to
    //    handle ExecutionException properly later, exactly like a flaky
    //    downstream service would in production.
    // ========================================================================

    static class OrderRepository {
        static Order findById(String orderId) throws InterruptedException {
            log("DB: fetching order " + orderId);
            Thread.sleep(300); // simulate DB round-trip
            return new Order(orderId, "PROD-101", 2, 199.98);
        }
    }

    static class InventoryService {
        static InventoryResult checkStock(Order order) throws InterruptedException {
            log("Inventory service: checking stock for " + order.productId);
            Thread.sleep(500);
            if (Math.random() < 0.2) throw new RuntimeException("Inventory service timed out");
            return new InventoryResult(true, 48);
        }

        // CompletableFuture's supplyAsync() takes a Supplier<T>, whose get() method
        // cannot declare checked exceptions - so we wrap the checked InterruptedException
        // in an unchecked CompletionException. This is the standard adapter pattern
        // when bridging old-style "throws InterruptedException" code into CompletableFuture.
        static InventoryResult checkStockUnchecked(Order order) {
            try { return checkStock(order); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new CompletionException(e); }
        }
    }

    static class PaymentService {
        static PaymentResult charge(Order order) throws InterruptedException {
            log("Payment service: charging $" + order.amount);
            Thread.sleep(700);
            if (Math.random() < 0.2) throw new RuntimeException("Card declined");
            return new PaymentResult(UUID.randomUUID().toString());
        }

        static PaymentResult chargeUnchecked(Order order) {
            try { return charge(order); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new CompletionException(e); }
        }
    }

    static class ShippingService {
        static ShippingResult estimate(Order order) throws InterruptedException {
            log("Shipping service: calculating delivery for " + order.orderId);
            Thread.sleep(400);
            return new ShippingResult("3-5 business days", 9.99);
        }

        static ShippingResult estimateUnchecked(Order order) {
            try { return estimate(order); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new CompletionException(e); }
        }
    }

    private static void log(String msg) {
        System.out.println("[" + Thread.currentThread().getName() + "] " + msg);
    }

    // ========================================================================
    // 3A. APPROACH A: Future + Callable  (java.util.concurrent basics)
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

    static class FutureBasedOrderProcessor {
        private final ExecutorService executor;

        FutureBasedOrderProcessor(ExecutorService executor) {
            this.executor = executor;
        }

        OrderSummary process(String orderId) {
            OrderSummary summary = new OrderSummary();
            summary.orderId = orderId;

            try {
                // Step 1: must happen first, the other 3 calls need the Order object.
                Order order = OrderRepository.findById(orderId);

                // Step 2: fire all 3 independent calls at once. Each submit() returns
                // instantly - by the time we reach the next line, all 3 tasks are
                // already running concurrently on different pool threads.
                Future<InventoryResult> inventoryFuture = executor.submit(() -> InventoryService.checkStock(order));
                Future<PaymentResult> paymentFuture     = executor.submit(() -> PaymentService.charge(order));
                Future<ShippingResult> shippingFuture   = executor.submit(() -> ShippingService.estimate(order));

                // Step 3: collect results. Each get() is wrapped in ITS OWN try/catch
                // so that one failure doesn't stop us from reading the other two results.
                summary.inventory = safeGet(inventoryFuture, "Inventory", summary.errors);
                summary.payment   = safeGet(paymentFuture, "Payment", summary.errors);
                summary.shipping  = safeGet(shippingFuture, "Shipping", summary.errors);

            } catch (InterruptedException e) {
                // Always restore the interrupt flag instead of swallowing it -
                // this lets calling code / thread pools know a shutdown was requested.
                Thread.currentThread().interrupt();
                summary.errors.add("Order DB lookup was interrupted");
            }
            return summary;
        }

        /** Centralizes the get()-with-timeout-and-exception-handling pattern
         *  so we don't repeat the try/catch 3 times. */
        private <T> T safeGet(Future<T> future, String label, List<String> errors) {
            try {
                return future.get(2, TimeUnit.SECONDS);
            } catch (ExecutionException e) {
                // The task itself threw an exception - unwrap it with getCause().
                errors.add(label + " failed: " + e.getCause().getMessage());
            } catch (TimeoutException e) {
                // The task is taking too long - cancel it so it doesn't keep
                // running/wasting a pool thread, then move on.
                errors.add(label + " timed out");
                future.cancel(true);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                errors.add(label + " interrupted");
            }
            return null;
        }
    }

    // ========================================================================
    // 3B. APPROACH B: CompletableFuture  (modern, composable, non-blocking-friendly)
    //
    //   - supplyAsync(Supplier<T>, executor) starts work on the given pool
    //     immediately and returns a CompletableFuture<T> you can chain off.
    //   - exceptionally(fn) lets you supply a fallback value INLINE if that
    //     one stage fails, instead of crashing the whole chain.
    //   - allOf(...) lets you wait for several independent futures to finish
    //     together without manually calling get() on each one.
    //   - thenCompose is for "this stage's result is needed to START the next
    //     async stage" (flatMap-like). thenCombine is for "merge 2 already-
    //     running independent results together".
    // ========================================================================

    static class CompletableFutureOrderProcessor {
        private final Executor executor;

        CompletableFutureOrderProcessor(Executor executor) {
            this.executor = executor;
        }

        OrderSummary process(String orderId) {
            OrderSummary summary = new OrderSummary();
            summary.orderId = orderId;

            CompletableFuture<Order> orderFuture = CompletableFuture.supplyAsync(() -> {
                try {
                    return OrderRepository.findById(orderId);
                } catch (InterruptedException e) {
                    throw new CompletionException(e); // CompletableFuture chains need unchecked exceptions
                }
            }, executor);

            // thenCompose: once we HAVE the order, kick off the 3 parallel async calls.
            CompletableFuture<Void> pipeline = orderFuture.thenCompose(order -> {

                CompletableFuture<InventoryResult> invFuture = CompletableFuture
                        .supplyAsync(() -> InventoryService.checkStockUnchecked(order), executor)
                        .exceptionally(ex -> {
                            summary.errors.add("Inventory failed: " + rootMessage(ex));
                            return null; // fallback value so the chain keeps going
                        });

                CompletableFuture<PaymentResult> payFuture = CompletableFuture
                        .supplyAsync(() -> PaymentService.chargeUnchecked(order), executor)
                        .exceptionally(ex -> {
                            summary.errors.add("Payment failed: " + rootMessage(ex));
                            return null;
                        });

                CompletableFuture<ShippingResult> shipFuture = CompletableFuture
                        .supplyAsync(() -> ShippingService.estimateUnchecked(order), executor)
                        .exceptionally(ex -> {
                            summary.errors.add("Shipping failed: " + rootMessage(ex));
                            return null;
                        });

                // allOf waits for all 3 - none of them will throw past this point
                // because we already handled failures with exceptionally() above.
                return CompletableFuture.allOf(invFuture, payFuture, shipFuture)
                        .thenRun(() -> {
                            summary.inventory = invFuture.join();
                            summary.payment = payFuture.join();
                            summary.shipping = shipFuture.join();
                        });
            });

            try {
                pipeline.get(5, TimeUnit.SECONDS); // block here only once, at the very end
            } catch (Exception e) {
                summary.errors.add("Order pipeline failed: " + rootMessage(e));
            }
            return summary;
        }

        private static String rootMessage(Throwable t) {
            Throwable cause = t;
            while (cause.getCause() != null) cause = cause.getCause();
            return cause.getMessage();
        }
    }

    // ========================================================================
    // 3C. APPROACH C: Batch processing MANY orders at once
    //
    //   - invokeAll(tasks): submits a whole list of Callables and BLOCKS until
    //     ALL of them are done (or the optional timeout expires). Good when
    //     you need every result before continuing, e.g. a nightly batch job.
    //   - ExecutorCompletionService: submits tasks the same way, but lets you
    //     pull results out in the ORDER THEY FINISH (not the order you
    //     submitted them). Great for "show results to the user as they come
    //     in" or "process whichever finishes first".
    // ========================================================================

    static List<OrderSummary> processManyOrders_invokeAll(ExecutorService executor, List<String> orderIds)
            throws InterruptedException {

        FutureBasedOrderProcessor processor = new FutureBasedOrderProcessor(executor);

        // Each "task" here is itself a mini orchestration of 4 calls (see processor.process).
        List<Callable<OrderSummary>> tasks = new ArrayList<>();
        for (String id : orderIds) {
            tasks.add(() -> processor.process(id));
        }

        // Blocks until every order is fully processed (success or failure - process()
        // never throws, it records errors inside OrderSummary instead).
        List<Future<OrderSummary>> futures = executor.invokeAll(tasks, 10, TimeUnit.SECONDS);

        List<OrderSummary> results = new ArrayList<>();
        for (Future<OrderSummary> f : futures) {
            try {
                results.add(f.get());
            } catch (ExecutionException e) {
                log("Unexpected failure processing an order: " + e.getCause());
            }
        }
        return results;
    }

    static void processManyOrders_completionService(ExecutorService executor, List<String> orderIds)
            throws InterruptedException {

        FutureBasedOrderProcessor processor = new FutureBasedOrderProcessor(executor);
        CompletionService<OrderSummary> completionService = new ExecutorCompletionService<>(executor);

        for (String id : orderIds) {
            completionService.submit(() -> processor.process(id));
        }

        // take() blocks until THE NEXT task to finish is ready - we print results
        // as soon as each order is done, instead of waiting for the slowest one.
        for (int i = 0; i < orderIds.size(); i++) {
            try {
                Future<OrderSummary> finished = completionService.take();
                log("Order finished (in completion order): " + finished.get());
            } catch (ExecutionException e) {
                log("Order processing threw: " + e.getCause());
            }
        }
    }

    // ========================================================================
    // 4. GRACEFUL SHUTDOWN  -  the part most tutorials skip
    //
    //   shutdown()       -> stop accepting NEW tasks, but let already-submitted
    //                        tasks finish naturally. Non-blocking, returns immediately.
    //   awaitTermination -> BLOCKS the calling thread up to a timeout, waiting
    //                        for the pool to actually finish those tasks.
    //   shutdownNow()    -> interrupts running tasks and drains the queue of
    //                        anything not yet started. Use as a fallback if
    //                        awaitTermination times out, or on an emergency exit.
    //
    //   Rule of thumb: shutdown() + awaitTermination() in a finally block is
    //   the standard pattern. shutdownNow() is the escape hatch, not the default.
    // ========================================================================

    static void shutdownGracefully(ExecutorService executor) {
        executor.shutdown(); // (1) stop taking new work
        try {
            // (2) give running tasks a real chance to finish
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                log("Pool did not terminate in time, forcing shutdownNow()...");
                List<Runnable> dropped = executor.shutdownNow(); // (3) interrupt + drain queue
                log(dropped.size() + " queued tasks were never started.");

                // (4) wait once more - shutdownNow() doesn't guarantee instant death,
                // it just sends interrupts; well-behaved tasks still need a moment to exit.
                if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                    log("Executor still did not terminate - giving up.");
                }
            }
        } catch (InterruptedException ie) {
            // We were interrupted WHILE waiting - re-cancel everything and
            // restore the interrupt flag rather than ignoring it.
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    // ========================================================================
    // 5. MAIN - run everything and SEE the difference
    // ========================================================================

    public static void main(String[] args) throws Exception {

        // Sizing note: this is I/O-bound work (network/DB calls, not CPU crunching),
        // so a pool larger than the CPU core count is normal and expected - threads
        // spend most of their time BLOCKED waiting on Thread.sleep()/network, not
        // computing. For real I/O-bound work, size based on expected concurrency
        // and downstream service capacity, not just Runtime.getRuntime().availableProcessors().
        ExecutorService executor = Executors.newFixedThreadPool(6);

        try {
            System.out.println("\n================ APPROACH A: Future/Callable ================");
            FutureBasedOrderProcessor futureProcessor = new FutureBasedOrderProcessor(executor);
            OrderSummary summaryA = futureProcessor.process("ORD-1001");
            System.out.println("Result A:" + summaryA);

            System.out.println("\n================ APPROACH B: CompletableFuture ================");
            CompletableFutureOrderProcessor cfProcessor = new CompletableFutureOrderProcessor(executor);
            OrderSummary summaryB = cfProcessor.process("ORD-1002");
            System.out.println("Result B:" + summaryB);

            System.out.println("\n================ APPROACH C1: invokeAll (batch, wait-for-all) ================");
            List<String> orderIds = List.of("ORD-2001", "ORD-2002", "ORD-2003");
            List<OrderSummary> batchResults = processManyOrders_invokeAll(executor, orderIds);
            batchResults.forEach(s -> System.out.println("Batch result:" + s));

            System.out.println("\n================ APPROACH C2: CompletionService (results as they finish) ================");
            processManyOrders_completionService(executor, orderIds);

        } finally {
            // ALWAYS shut down in a finally block - an exception above must not
            // leak the thread pool and leave the JVM unable to exit.
            System.out.println("\n================ SHUTTING DOWN ================");
            shutdownGracefully(executor);
            System.out.println("Pool terminated: " + executor.isTerminated());
        }
    }
}
