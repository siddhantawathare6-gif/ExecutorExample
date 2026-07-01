package com.order.process.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.*;

@Component
public class GetSafeOrderProcessing {

    private static final Logger log = LoggerFactory.getLogger(GetSafeOrderProcessing.class);


    public <T> T safeGet(Future<T> future, String label, List<String> errors) {
        try {
            return future.get(2, TimeUnit.SECONDS);
        } catch (ExecutionException executionException) {
            // The task itself threw an exception - unwrap it with getCause().
            errors.add(label + " failed: " + executionException.getCause().getMessage());
        } catch (TimeoutException timeoutException) {
            // The task is taking too long - cancel it so it doesn't keep
            // running/wasting a pool thread, then move on.
            errors.add(label + " timed out");
            future.cancel(true);
        } catch (InterruptedException interruptedException) {
            Thread.currentThread().interrupt();
            errors.add(label + " interrupted");
        }
        return null;
    }

    public void shutdownGracefully(ExecutorService executor) {
        executor.shutdown(); // (1) stop taking new work
        try {
            // (2) give running tasks a real chance to finish
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                log.info("Pool did not terminate in time, forcing shutdownNow()...");
                List<Runnable> dropped = executor.shutdownNow(); // (3) interrupt + drain queue
                log.info(dropped.size() + " queued tasks were never started.");

                // (4) wait once more - shutdownNow() doesn't guarantee instant death,
                // it just sends interrupts; well-behaved tasks still need a moment to exit.
                if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                    log.info("Executor still did not terminate - giving up.");
                }
            }
        } catch (InterruptedException ie) {
            // We were interrupted WHILE waiting - re-cancel everything and
            // restore the interrupt flag rather than ignoring it.
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }

    }

    public String rootMessage(Throwable t) {
        Throwable cause = t;
        while (cause.getCause() != null) cause = cause.getCause();
        return cause.getMessage();
    }
}
