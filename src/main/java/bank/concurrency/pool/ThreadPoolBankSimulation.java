
package bank.concurrency.pool;

import bank.concurrency.ConcurrentBank;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public class ThreadPoolBankSimulation {

    private static final int REQUEST_COUNT = 1200;
    private static final int FIXED_POOL_SIZE = 4;

    private static final boolean MONITOR_DEMO_MODE = true;
    private static final int BATCH_SIZE = 20;
    private static final long BATCH_PAUSE_MS = 40;

    private record RunResult(
            String mode,
            double milliseconds,
            int workers,
            int peakOutstanding,
            int received,
            int submitted,
            int completed,
            long success,
            long rejected,
            long errors,
            boolean invariantOk,
            int monitorChecks
    ) {
    }

    public static void main(String[] args)
            throws InterruptedException {

        String selectedMode =
                args.length == 0
                        ? "all"
                        : args[0].toLowerCase(Locale.ROOT);

        List<String> modes = switch (selectedMode) {
            case "single" -> List.of("single");
            case "fixed" -> List.of("fixed");
            case "cached" -> List.of("cached");
            case "all" -> List.of(
                    "single", "fixed", "cached"
            );
            default -> throw new IllegalArgumentException(
                    "Mode must be single, fixed, cached or all"
            );
        };

        List<TransferRequest> requests =
                createRequests();

        List<RunResult> reports =
                new ArrayList<>();

        for (String mode : modes) {
            reports.add(
                    runExperiment(mode, requests)
            );
        }

        System.out.println();
        System.out.println(
                "=== EXECUTOR COMPARISON ==="
        );

        System.out.printf(
                "%-8s %12s %10s %14s%n",
                "Mode",
                "Time (ms)",
                "Workers",
                "Peak pending"
        );

        for (RunResult report : reports) {
            System.out.printf(
                    Locale.US,
                    "%-8s %12.2f %10d %14d%n",
                    report.mode(),
                    report.milliseconds(),
                    report.workers(),
                    report.peakOutstanding()
            );
        }

        System.out.println();

        for (RunResult report : reports) {
            System.out.println(
                    report.mode()
                            + ": received=" + report.received()
                            + ", submitted=" + report.submitted()
                            + ", completed=" + report.completed()
                            + ", success=" + report.success()
                            + ", rejected=" + report.rejected()
                            + ", errors=" + report.errors()
                            + ", invariant="
                            + (report.invariantOk()
                            ? "OK" : "BROKEN")
                            + ", monitorChecks="
                            + report.monitorChecks()
            );
        }
    }

    private static RunResult runExperiment(
            String mode,
            List<TransferRequest> requests)
            throws InterruptedException {

        List<BankAccount> accounts =
                createAccounts();

        ConcurrentBank bank =
                new ConcurrentBank(accounts);

        double initialTotal =
                bank.totalBalance();

        ExecutorService executor =
                createExecutor(mode);

        BankTransferProcessor processor =
                new BankTransferProcessor(
                        bank,
                        accounts
                );

        TransferDispatcher dispatcher =
                new TransferDispatcher(
                        executor,
                        processor
                );

        ScheduledBankMonitor monitor =
                new ScheduledBankMonitor(
                        bank,
                        dispatcher,
                        initialTotal
                );

        ScheduledExecutorService scheduler =
                Executors.newSingleThreadScheduledExecutor();

        ScheduledFuture<?> monitorTask =
                scheduler.scheduleAtFixedRate(
                        monitor,
                        0,
                        1,
                        TimeUnit.SECONDS
                );

        Map<Long, Future<TransferResult>> futures =
                new LinkedHashMap<>();

        Map<Long, TransferResult> results;

        System.out.println();
        System.out.println(
                "=== RUNNING "
                        + mode.toUpperCase(Locale.ROOT)
                        + " ==="
        );

        long startTime = System.nanoTime();

        try {
            for (int i = 0; i < requests.size(); i++) {

                TransferRequest request =
                        requests.get(i);

                Future<TransferResult> future =
                        dispatcher.submit(request);

                futures.put(
                        request.id(),
                        future
                );

                if (MONITOR_DEMO_MODE
                        && (i + 1) % BATCH_SIZE == 0) {

                    Thread.sleep(BATCH_PAUSE_MS);
                }
            }

            // Новые заявки больше не принимаются.
            executor.shutdown();

            FutureResultCollector collector =
                    new FutureResultCollector();

            // Собираем результаты всех 1200 заявок.
            results = collector.collect(
                    futures,
                    30,
                    TimeUnit.SECONDS
            );

            if (!executor.awaitTermination(
                    30,
                    TimeUnit.SECONDS
            )) {
                throw new IllegalStateException(
                        "Executor did not terminate: " + mode
                );
            }

        } finally {
            if (!executor.isTerminated()) {
                executor.shutdownNow();
            }

            monitorTask.cancel(false);
            scheduler.shutdown();

            if (!scheduler.awaitTermination(
                    5,
                    TimeUnit.SECONDS
            )) {
                scheduler.shutdownNow();
            }
        }

        long endTime = System.nanoTime();

        double milliseconds =
                (endTime - startTime) / 1_000_000.0;

        double finalTotal =
                bank.totalBalance();

        long success = countStatus(
                results,
                TransferResult.Status.SUCCESS
        );

        long rejected = countStatus(
                results,
                TransferResult.Status.REJECTED
        );

        long errors = countStatus(
                results,
                TransferResult.Status.ERROR
        );

        boolean invariantOk =
                Double.compare(
                        initialTotal,
                        finalTotal
                ) == 0;

        System.out.println();
        System.out.println("=== FUTURE REPORT ===");

        System.out.println(
                "Received: " + dispatcher.getReceived()
        );

        System.out.println(
                "Submitted: " + dispatcher.getSubmitted()
        );

        System.out.println(
                "Completed: " + dispatcher.getCompleted()
        );

        System.out.println(
                "Results: " + results.size()
        );

        System.out.println("SUCCESS: " + success);
        System.out.println("REJECTED: " + rejected);
        System.out.println("ERROR: " + errors);

        System.out.printf(
                "Initial total: %.0f%n",
                initialTotal
        );

        System.out.printf(
                "Final total: %.0f%n",
                finalTotal
        );

        System.out.println(
                "Bank invariant: "
                        + (invariantOk ? "OK" : "BROKEN")
        );

        System.out.println(
                "Monitor checks: " + monitor.getChecks()
        );

        System.out.println(
                "Monitor violations: "
                        + monitor.getViolations()
        );

        System.out.println(
                "Scheduler stopped: "
                        + scheduler.isTerminated()
        );

        if (dispatcher.getSubmitted() != requests.size()
                || results.size() != requests.size()
                || success + rejected + errors != requests.size()) {

            throw new IllegalStateException(
                    "Not all requests have final results"
            );
        }

        if (!invariantOk) {
            throw new IllegalStateException(
                    "Bank invariant broken: " + mode
            );
        }

        return new RunResult(
                mode,
                milliseconds,
                dispatcher.getUniqueWorkerCount(),
                dispatcher.getPeakOutstanding(),
                dispatcher.getReceived(),
                dispatcher.getSubmitted(),
                dispatcher.getCompleted(),
                success,
                rejected,
                errors,
                invariantOk,
                monitor.getChecks()
        );
    }

    private static long countStatus(
            Map<Long, TransferResult> results,
            TransferResult.Status status) {

        return results.values().stream()
                .filter(result -> result.status() == status)
                .count();
    }

    private static ExecutorService createExecutor(
            String mode) {

        return switch (mode) {
            case "single" ->
                    Executors.newSingleThreadExecutor();

            case "fixed" ->
                    Executors.newFixedThreadPool(
                            FIXED_POOL_SIZE
                    );

            case "cached" ->
                    Executors.newCachedThreadPool();

            default ->
                    throw new IllegalArgumentException(
                            "Unknown mode: " + mode
                    );
        };
    }

    private static List<BankAccount> createAccounts() {

        return List.of(
                createAccount("1000000001"),
                createAccount("1000000002"),
                createAccount("1000000003"),
                createAccount("1000000004"),
                createAccount("1000000005")
        );
    }

    private static BankAccount createAccount(
            String number) {

        return new DebitAccount(
                new AccountNumber(number),
                "Client",
                100_000
        );
    }

    private static List<TransferRequest> createRequests() {

        List<TransferRequest> requests =
                new ArrayList<>();

        for (int id = 1; id <= REQUEST_COUNT; id++) {

            String from =
                    "100000000" + ((id % 5) + 1);

            String to =
                    "100000000" + (((id + 1) % 5) + 1);

            TransferRequest request;

            if (id % 12 == 0) {

                request = new TransferRequest(
                        id, from, to, 0
                );

            } else if (id % 12 == 1) {

                request = new TransferRequest(
                        id, "9999999999", to, 500
                );

            } else if (id % 12 == 2) {

                request = new TransferRequest(
                        id, from, to, 200_000
                );

            } else if (id % 12 == 3) {

                request = new TransferRequest(
                        id, from, to, -100
                );

            } else {

                request = new TransferRequest(
                        id,
                        from,
                        to,
                        (id % 100) + 1
                );
            }

            requests.add(request);
        }

        return List.copyOf(requests);
    }
}
