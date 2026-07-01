package com.order.process;

import com.order.process.component._1FutureCallableBasedOrderProcessor;
import com.order.process.component._2CompletableFutureBasedOrderProcessor;
import com.order.process.component._3ProcessManyOrders_invokeAll;
import com.order.process.component._4ProcessManyOrders_invokeAll;
import com.order.process.dto.OrderSummary;
import com.order.process.util.GetSafeOrderProcessing;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

//@SpringBootApplication
public class OrderProcessingApplication {

	public static void main(String[] args) throws Exception {
		//SpringApplication.run(OrderProcessingApplication.class, args);

        // Sizing note: this is I/O-bound work (network/DB calls, not CPU crunching),
        // so a pool larger than the CPU core count is normal and expected - threads
        // spend most of their time BLOCKED waiting on Thread.sleep()/network, not
        // computing. For real I/O-bound work, size based on expected concurrency
        // and downstream service capacity, not just Runtime.getRuntime().availableProcessors().
        GetSafeOrderProcessing getSafeOrderProcessing=new GetSafeOrderProcessing();
        ExecutorService executor = Executors.newFixedThreadPool(6);
        try {
           /* System.out.println("\n================ APPROACH A: Future/Callable ================");
            _1FutureCallableBasedOrderProcessor futureProcessor = new _1FutureCallableBasedOrderProcessor(executor);
            OrderSummary summaryA = futureProcessor.process("ORD-1001");
            System.out.println("Result A:" + summaryA);*/

            /*System.out.println("\n================ APPROACH B: CompletableFuture ================");
            _2CompletableFutureBasedOrderProcessor cfProcessor = new _2CompletableFutureBasedOrderProcessor(executor);
            OrderSummary summaryB = cfProcessor.process("ORD-1002");
            System.out.println("Result B:" + summaryB);*/

           /* System.out.println("\n================ APPROACH C1: invokeAll (batch, wait-for-all) ================");
            _3ProcessManyOrders_invokeAll processManyOrdersInvokeAll=new _3ProcessManyOrders_invokeAll(executor);
            List<String> orderIds = List.of("ORD-2001", "ORD-2002", "ORD-2003");
            List<OrderSummary> batchResults = processManyOrdersInvokeAll.getOrderSummary(executor, orderIds);
            batchResults.forEach(s -> System.out.println("Batch result:" + s));*/

            System.out.println("\n================ APPROACH C2: CompletionService (results as they finish) ================");
            _4ProcessManyOrders_invokeAll processManyOrdersComplitionServiceInvokeAll=
                    new _4ProcessManyOrders_invokeAll(executor);
            List<String> order_Ids = List.of("ORD-2001", "ORD-2002", "ORD-2003");
            processManyOrdersComplitionServiceInvokeAll.getOrderSummary(executor,order_Ids);

        } finally {
            // ALWAYS shut down in a finally block - an exception above must not
            // leak the thread pool and leave the JVM unable to exit.
            System.out.println("\n================ SHUTTING DOWN ================");
            getSafeOrderProcessing.shutdownGracefully(executor);
            System.out.println("Pool terminated: " + executor.isTerminated());
        }
    }
}
