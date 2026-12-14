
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

    private final AtomicInteger outstanding =
            new AtomicInteger();

    private final AtomicInteger peakOutstanding =
            new AtomicInteger();

    private final Set<Long> requestIds =
            ConcurrentHashMap.newKeySet();

    private final Set<String> workerNames =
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

        int currentOutstanding =
                outstanding.incrementAndGet();

        peakOutstanding.accumulateAndGet(
                currentOutstanding,
                Math::max
        );

        try {
            executor.execute(() -> {

                String workerName =
                        Thread.currentThread().getName();

                workerNames.add(workerName);

                if (request.id() <= 10) {
                    System.out.println(
                            "[WORKER] request="
                                    + request.id()
                                    + " thread="
                                    + workerName
                    );
                }

                try {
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

                } finally {
                    completed.incrementAndGet();
                    outstanding.decrementAndGet();
                }
            });

            submitted.incrementAndGet();

        } catch (RejectedExecutionException exception) {
            outstanding.decrementAndGet();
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

    public int getOutstanding() {
        return outstanding.get();
    }

    public int getPeakOutstanding() {
        return peakOutstanding.get();
    }

    public int getUniqueWorkerCount() {
        return workerNames.size();
    }

    public Set<String> getWorkerNames() {
        return Set.copyOf(workerNames);
    }

    public Map<Long, TransferResult> getResults() {
        return Map.copyOf(results);
    }
}
