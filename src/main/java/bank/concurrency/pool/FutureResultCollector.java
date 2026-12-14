
package bank.concurrency.pool;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class FutureResultCollector {

    public Map<Long, TransferResult> collect(
            Map<Long, Future<TransferResult>> futures,
            long timeout,
            TimeUnit unit
    ) throws InterruptedException {

        if (futures == null || unit == null) {
            throw new IllegalArgumentException(
                    "Futures and time unit must not be null"
            );
        }

        if (timeout <= 0) {
            throw new IllegalArgumentException(
                    "Timeout must be positive"
            );
        }

        Map<Long, TransferResult> results =
                new LinkedHashMap<>();

        try {
            for (Map.Entry<Long, Future<TransferResult>> entry
                    : futures.entrySet()) {

                long requestId = entry.getKey();
                Future<TransferResult> future =
                        entry.getValue();

                TransferResult result;

                try {
                    result = future.get(timeout, unit);

                    if (result == null
                            || result.requestId() != requestId) {

                        result = error(
                                requestId,
                                "Missing or mismatched task result"
                        );
                    }

                } catch (ExecutionException exception) {

                    Throwable cause =
                            exception.getCause();

                    String message = cause == null
                            ? exception.toString()
                            : cause.toString();

                    System.err.println(
                            "[ERROR] request="
                                    + requestId
                                    + " execution failed: "
                                    + message
                    );

                    result = error(requestId, message);

                } catch (TimeoutException exception) {

                    future.cancel(true);

                    System.err.println(
                            "[TIMEOUT] request="
                                    + requestId
                    );

                    result = error(
                            requestId,
                            "Task exceeded timeout"
                    );

                } catch (CancellationException exception) {

                    result = error(
                            requestId,
                            "Task was cancelled"
                    );
                }

                results.put(requestId, result);
            }

        } catch (InterruptedException exception) {

            for (Future<TransferResult> future
                    : futures.values()) {

                if (!future.isDone()) {
                    future.cancel(true);
                }
            }

            Thread.currentThread().interrupt();
            throw exception;
        }

        return Map.copyOf(results);
    }

    private TransferResult error(
            long requestId,
            String message) {

        return new TransferResult(
                requestId,
                TransferResult.Status.ERROR,
                message
        );
    }
}
