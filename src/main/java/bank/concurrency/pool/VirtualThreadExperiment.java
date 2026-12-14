
package bank.concurrency.pool;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

public class VirtualThreadExperiment {

    private static final int TASK_COUNT = 1200;
    private static final int FIXED_POOL_SIZE = 16;
    private static final long IO_DELAY_MS = 50;

    public record ExperimentResult(
            String mode,
            int tasks,
            int completed,
            int uniqueWorkers,
            double milliseconds,
            boolean terminated
    ) {
    }

    public static void main(String[] args)
            throws Exception {

        System.out.println(
                "=== VIRTUAL THREAD EXPERIMENT ==="
        );

        System.out.println("Java: " +
                Runtime.version());

        System.out.println("Tasks: " + TASK_COUNT);
        System.out.println(
                "Simulated I/O: " + IO_DELAY_MS + " ms"
        );

        ExperimentResult fixed = runExperiment(
                "fixed",
                TASK_COUNT,
                IO_DELAY_MS,
                FIXED_POOL_SIZE
        );

        ExperimentResult virtual = runExperiment(
                "virtual",
                TASK_COUNT,
                IO_DELAY_MS,
                FIXED_POOL_SIZE
        );

        System.out.println();
        System.out.println("=== COMPARISON ===");

        System.out.printf(
                "%-10s %12s %12s %12s%n",
                "Mode",
                "Time (ms)",
                "Workers",
                "Completed"
        );

        printResult(fixed);
        printResult(virtual);

        if (virtual.milliseconds() > 0) {
            System.out.printf(
                    Locale.US,
                    "%nFixed / Virtual ratio: %.2fx%n",
                    fixed.milliseconds()
                            / virtual.milliseconds()
            );
        }

        System.out.println();
        System.out.println(
                "All executors terminated: "
                        + (fixed.terminated()
                        && virtual.terminated())
        );
    }

    public static ExperimentResult runExperiment(
            String mode,
            int taskCount,
            long ioDelayMillis,
            int fixedPoolSize
    ) throws InterruptedException,
            ExecutionException,
            TimeoutException {

        if (!"fixed".equals(mode)
                && !"virtual".equals(mode)) {
            throw new IllegalArgumentException(
                    "Mode must be fixed or virtual"
            );
        }

        if (taskCount <= 0
                || ioDelayMillis < 0
                || fixedPoolSize <= 0) {
            throw new IllegalArgumentException(
                    "Invalid experiment parameters"
            );
        }

        ExecutorService executor =
                "fixed".equals(mode)
                        ? Executors.newFixedThreadPool(
                        fixedPoolSize)
                        : Executors.newVirtualThreadPerTaskExecutor();

        Set<Long> threadIds =
                ConcurrentHashMap.newKeySet();

        AtomicInteger completed =
                new AtomicInteger();

        List<Future<?>> futures =
                new ArrayList<>();

        System.out.println();
        System.out.println(
                "[START] " + mode.toUpperCase(Locale.ROOT)
        );

        long startTime = System.nanoTime();

        try {
            for (int i = 0; i < taskCount; i++) {

                futures.add(
                        executor.submit(() -> {

                            Thread thread =
                                    Thread.currentThread();

                            threadIds.add(
                                    thread.threadId()
                            );

                            try {
                                // Имитируем блокирующее I/O.
                                Thread.sleep(ioDelayMillis);

                                completed.incrementAndGet();

                            } catch (InterruptedException exception) {
                                Thread.currentThread().interrupt();
                                throw new IllegalStateException(
                                        "I/O simulation interrupted",
                                        exception
                                );
                            }
                        })
                );
            }

            // Новые задачи больше не принимаем.
            executor.shutdown();

            // Получаем результаты завершения всех задач.
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }

        } finally {
            if (!executor.isShutdown()) {
                executor.shutdown();
            }

            if (!executor.awaitTermination(
                    5,
                    TimeUnit.SECONDS
            )) {
                executor.shutdownNow();

                if (!executor.awaitTermination(
                        5,
                        TimeUnit.SECONDS
                )) {
                    System.err.println(
                            "[WARNING] Executor did not terminate"
                    );
                }
            }
        }

        long endTime = System.nanoTime();

        double milliseconds =
                (endTime - startTime) / 1_000_000.0;

        ExperimentResult result =
                new ExperimentResult(
                        mode,
                        taskCount,
                        completed.get(),
                        threadIds.size(),
                        milliseconds,
                        executor.isTerminated()
                );

        System.out.printf(
                Locale.US,
                "[FINISH] %s: %.2f ms, workers=%d%n",
                mode,
                milliseconds,
                result.uniqueWorkers()
        );

        return result;
    }

    private static void printResult(
            ExperimentResult result
    ) {
        System.out.printf(
                Locale.US,
                "%-10s %12.2f %12d %12d%n",
                result.mode(),
                result.milliseconds(),
                result.uniqueWorkers(),
                result.completed()
        );
    }
}
