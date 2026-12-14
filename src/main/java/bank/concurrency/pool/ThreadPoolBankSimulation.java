
package bank.concurrency.pool;

import bank.concurrency.ConcurrentBank;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class ThreadPoolBankSimulation {

    private static final int REQUEST_COUNT = 1200;
    private static final int FIXED_POOL_SIZE = 4;

    private record RunResult(
            String mode,
            double milliseconds,
            int uniqueWorkers,
            int peakOutstanding,
            int received,
            int submitted,
            int completed,
            long successful,
            long rejected,
            long errors,
            boolean invariantOk
    ) {
    }

    public static void main(String[] args)
            throws InterruptedException {

        String selectedMode =
                args.length == 0
                        ? "all"
                        : args[0].toLowerCase(Locale.ROOT);

        List<String> modes;

        switch (selectedMode) {
            case "single":
            case "fixed":
            case "cached":
                modes = List.of(selectedMode);
                break;

            case "all":
                modes = List.of(
                        "single",
                        "fixed",
                        "cached"
                );
                break;

            default:
                throw new IllegalArgumentException(
                        "Mode must be: single, fixed, cached or all"
                );
        }

        // Одна и та же последовательность заявок
        // используется для всех режимов.
        List<TransferRequest> requests =
                createRequests();

        List<RunResult> results =
                new ArrayList<>();

        for (String mode : modes) {
            results.add(
                    runExperiment(mode, requests)
            );
        }

        System.out.println();
        System.out.println("=== EXECUTOR COMPARISON ===");

        System.out.printf(
                "%-8s %12s %10s %14s%n",
                "Mode",
                "Time (ms)",
                "Workers",
                "Peak pending"
        );

        for (RunResult result : results) {
            System.out.printf(
                    Locale.US,
                    "%-8s %12.2f %10d %14d%n",
                    result.mode(),
                    result.milliseconds(),
                    result.uniqueWorkers(),
                    result.peakOutstanding()
            );
        }

        System.out.println();

        for (RunResult result : results) {
            System.out.println(
                    result.mode()
                            + ": invariant="
                            + (result.invariantOk()
                            ? "OK"
                            : "BROKEN")
                            + ", received="
                            + result.received()
                            + ", submitted="
                            + result.submitted()
                            + ", completed="
                            + result.completed()
                            + ", success="
                            + result.successful()
                            + ", rejected="
                            + result.rejected()
                            + ", errors="
                            + result.errors()
            );
        }
    }

    private static RunResult runExperiment(
            String mode,
            List<TransferRequest> requests)
            throws InterruptedException {

        List<BankAccount> accounts =
                createAccounts();

        // Для каждого режима создаём новый банк
        // с одинаковыми начальными балансами.
        ConcurrentBank bank =
                new ConcurrentBank(accounts);

        double initialTotal =
                bank.totalBalance();

        BankTransferProcessor processor =
                new BankTransferProcessor(
                        bank,
                        accounts
                );

        ExecutorService executor =
                createExecutor(mode);

        TransferDispatcher dispatcher =
                new TransferDispatcher(
                        executor,
                        processor
                );

        System.out.println();
        System.out.println(
                "=== RUNNING " + mode.toUpperCase(Locale.ROOT) + " ==="
        );

        long startTime = System.nanoTime();

        try {
            for (TransferRequest request : requests) {
                dispatcher.dispatch(request);
            }
        } finally {
            executor.shutdown();
        }

        boolean finished;

        try {
            finished = executor.awaitTermination(
                    60,
                    TimeUnit.SECONDS
            );
        } catch (InterruptedException exception) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
            throw exception;
        }

        if (!finished) {
            executor.shutdownNow();

            throw new IllegalStateException(
                    "Executor timeout in mode: " + mode
            );
        }

        long endTime = System.nanoTime();

        double milliseconds =
                (endTime - startTime) / 1_000_000.0;

        double finalTotal =
                bank.totalBalance();

        Map<Long, TransferResult> resultMap =
                dispatcher.getResults();

        long successful =
                resultMap.values().stream()
                        .filter(result ->
                                result.status()
                                        == TransferResult.Status.SUCCESS
                        )
                        .count();

        long rejected =
                resultMap.values().stream()
                        .filter(result ->
                                result.status()
                                        == TransferResult.Status.REJECTED
                        )
                        .count();

        long errors =
                resultMap.values().stream()
                        .filter(result ->
                                result.status()
                                        == TransferResult.Status.ERROR
                        )
                        .count();

        boolean invariantOk =
                Double.compare(
                        initialTotal,
                        finalTotal
                ) == 0;

        System.out.println(
                "Worker names: "
                        + dispatcher.getWorkerNames()
        );

        System.out.printf(
                Locale.US,
                "Duration: %.2f ms%n",
                milliseconds
        );

        System.out.printf(
                "Initial total: %.0f%n",
                initialTotal
        );

        System.out.printf(
                "Final total: %.0f%n",
                finalTotal
        );

        if (dispatcher.getSubmitted() != requests.size()
                || dispatcher.getCompleted() != requests.size()
                || resultMap.size() != requests.size()) {

            throw new IllegalStateException(
                    "Some requests were not completed"
            );
        }

        if (!invariantOk) {
            throw new IllegalStateException(
                    "Bank invariant broken in mode: " + mode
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
                successful,
                rejected,
                errors,
                invariantOk
        );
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
