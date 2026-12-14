
package bank.concurrency.pool;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

public class TransferDispatcher {

    private final ExecutorService executor;
    private final BankTransferProcessor processor;

    private final AtomicInteger received =
            new AtomicInteger();

    private final AtomicInteger submitted =
            new AtomicInteger();

    private final AtomicInteger completed =
            new AtomicInteger();

    private final Set<Long> requestIds =
            ConcurrentHashMap.newKeySet();

    private final Map<Long, TransferResult> results =
            new ConcurrentHashMap<>();

    public TransferDispatcher(
            ExecutorService executor,
            BankTransferProcessor processor) {

        if (executor == null || processor == null) {
            throw new IllegalArgumentException(
                    "Executor and processor must not be null"
            );
        }

        this.executor = executor;
        this.processor = processor;
    }

    public void dispatch(TransferRequest request) {

        received.incrementAndGet();

        if (request == null || request.id() <= 0) {
            throw new IllegalArgumentException(
                    "Invalid request"
            );
        }

        if (!requestIds.add(request.id())) {
            throw new IllegalArgumentException(
                    "Duplicate request ID: " + request.id()
            );
        }

        try {
            executor.execute(() -> {

                if (request.id() <= 10) {
                    System.out.println(
                            "[WORKER] request="
                                    + request.id()
                                    + " thread="
                                    + Thread.currentThread().getName()
                    );
                }

                TransferResult result;

                try {
                    result = processor.process(request);
                } catch (RuntimeException exception) {
                    result = new TransferResult(
                            request.id(),
                            TransferResult.Status.ERROR,
                            exception.toString()
                    );
                }

                results.put(request.id(), result);
                completed.incrementAndGet();
            });

            submitted.incrementAndGet();

        } catch (RejectedExecutionException exception) {
            requestIds.remove(request.id());
            throw exception;
        }
    }

    public int getReceived() {
        return received.get();
    }

    public int getSubmitted() {
        return submitted.get();
    }

    public int getCompleted() {
        return completed.get();
    }

    public Map<Long, TransferResult> getResults() {
        return Map.copyOf(results);
    }
}
