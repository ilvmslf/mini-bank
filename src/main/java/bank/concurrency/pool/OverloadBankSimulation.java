
package bank.concurrency.pool;

import bank.concurrency.ConcurrentBank;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class OverloadBankSimulation {

    private static final int REQUEST_COUNT = 1200;

    private static final int POOL_SIZE = 4;
    private static final int QUEUE_CAPACITY = 8;

    public record Report(
            int received,
            int accepted,
            int completed,
            int successful,
            int businessRejected,
            int technicalErrors,
            int overloadRejected,
            double initialTotal,
            double finalTotal,
            boolean executorStopped
    ) {
    }

    public static void main(String[] args)
            throws InterruptedException {

        Report report = runExperiment();

        System.out.println();
        System.out.println("=== OVERLOAD REPORT ===");

        System.out.println(
                "Received requests: " + report.received()
        );

        System.out.println(
                "Accepted requests: " + report.accepted()
        );

        System.out.println(
                "Completed requests: " + report.completed()
        );

        System.out.println(
                "Successful transfers: " + report.successful()
        );

        System.out.println(
                "Business rejected: " + report.businessRejected()
        );

        System.out.println(
                "Technical errors: " + report.technicalErrors()
        );

        System.out.println(
                "Overload rejected: " + report.overloadRejected()
        );

        System.out.printf(
                "Initial total: %.0f%n",
                report.initialTotal()
        );

        System.out.printf(
                "Final total: %.0f%n",
                report.finalTotal()
        );

        System.out.println(
                "Bank invariant: "
                        + (Double.compare(
                        report.initialTotal(),
                        report.finalTotal()
                ) == 0 ? "OK" : "BROKEN")
        );

        System.out.println(
                "All requests accounted: "
                        + (report.received()
                        == report.successful()
                        + report.businessRejected()
                        + report.technicalErrors()
                        + report.overloadRejected())
        );

        System.out.println(
                "Executor stopped: "
                        + report.executorStopped()
        );
    }

    public static Report runExperiment()
            throws InterruptedException {

        List<BankAccount> accounts = List.of(
                createAccount("1000000001"),
                createAccount("1000000002"),
                createAccount("1000000003"),
                createAccount("1000000004"),
                createAccount("1000000005")
        );

        ConcurrentBank bank =
                new ConcurrentBank(accounts);

        double initialTotal = bank.totalBalance();

        BankTransferProcessor processor =
                new BankTransferProcessor(
                        bank,
                        accounts
                );

        ThreadPoolExecutor executor =
                new ThreadPoolExecutor(
                        POOL_SIZE,
                        POOL_SIZE,
                        0L,
                        TimeUnit.MILLISECONDS,
                        new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                        new ThreadPoolExecutor.AbortPolicy()
                );

        TransferDispatcher dispatcher =
                new TransferDispatcher(
                        executor,
                        processor
                );

        Map<Long, Future<TransferResult>> futures =
                new LinkedHashMap<>();

        // Отдельно фиксируем отклонённые из-за перегрузки заявки.
        Map<Long, TransferResult> overloadResults =
                new LinkedHashMap<>();

        // Сигнал, что все четыре worker уже заняты.
        CountDownLatch workersReady =
                new CountDownLatch(POOL_SIZE);

        // Сигнал разрешения продолжить выполнение.
        CountDownLatch releaseWorkers =
                new CountDownLatch(1);

        try {

            // Временно занимаем все рабочие потоки.
            for (int i = 0; i < POOL_SIZE; i++) {

                executor.execute(() -> {

                    workersReady.countDown();

                    try {
                        releaseWorkers.await();

                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    }
                });
            }

            // Убеждаемся, что рабочие потоки заняты.
            if (!workersReady.await(
                    5,
                    TimeUnit.SECONDS
            )) {
                throw new IllegalStateException(
                        "Worker threads did not start"
                );
            }

            // Отправляем 1200 банковских заявок.
            for (int id = 1; id <= REQUEST_COUNT; id++) {

                TransferRequest request =
                        createRequest(id);

                try {
                    Future<TransferResult> future =
                            dispatcher.submit(request);

                    futures.put(
                            request.id(),
                            future
                    );

                } catch (RejectedExecutionException exception) {

                    // Это отказ исполнителя, а не банковской логики.
                    TransferResult result =
                            new TransferResult(
                                    request.id(),
                                    TransferResult.Status.REJECTED,
                                    "OVERLOAD: executor queue is full"
                            );

                    overloadResults.put(
                            request.id(),
                            result
                    );
                }
            }

        } finally {

            // Освобождаем worker threads даже при ошибке.
            releaseWorkers.countDown();

            // Перестаём принимать новые задачи.
            executor.shutdown();

            boolean stopped;

            try {
                stopped = executor.awaitTermination(
                        15,
                        TimeUnit.SECONDS
                );

            } catch (InterruptedException exception) {
                executor.shutdownNow();
                Thread.currentThread().interrupt();
                throw exception;
            }

            if (!stopped) {
                executor.shutdownNow();

                if (!executor.awaitTermination(
                        5,
                        TimeUnit.SECONDS
                )) {
                    throw new IllegalStateException(
                            "Executor did not terminate"
                    );
                }
            }
        }

        // Получаем итоги всех принятых заявок.
        FutureResultCollector collector =
                new FutureResultCollector();

        Map<Long, TransferResult> acceptedResults =
                collector.collect(
                        futures,
                        5,
                        TimeUnit.SECONDS
                );

        int successful = 0;
        int businessRejected = 0;
        int technicalErrors = 0;

        for (TransferResult result : acceptedResults.values()) {

            switch (result.status()) {

                case SUCCESS ->
                        successful++;

                case REJECTED ->
                        businessRejected++;

                case ERROR ->
                        technicalErrors++;
            }
        }

        int overloadRejected =
                overloadResults.size();

        double finalTotal =
                bank.totalBalance();

        int received =
                dispatcher.getReceived();

        int accepted =
                dispatcher.getSubmitted();

        int completed =
                acceptedResults.size();

        if (received != REQUEST_COUNT) {
            throw new IllegalStateException(
                    "Incorrect received count"
            );
        }

        if (accepted + overloadRejected != received) {
            throw new IllegalStateException(
                    "Some requests were not accounted for"
            );
        }

        if (completed != accepted) {
            throw new IllegalStateException(
                    "Some accepted requests have no result"
            );
        }

        if (successful
                + businessRejected
                + technicalErrors != accepted) {

            throw new IllegalStateException(
                    "Incorrect result statistics"
            );
        }

        if (Double.compare(
                initialTotal,
                finalTotal
        ) != 0) {
            throw new IllegalStateException(
                    "Bank invariant broken"
            );
        }

        return new Report(
                received,
                accepted,
                completed,
                successful,
                businessRejected,
                technicalErrors,
                overloadRejected,
                initialTotal,
                finalTotal,
                executor.isTerminated()
        );
    }

    private static TransferRequest createRequest(int id) {

        String from = "1000000001";
        String to = "1000000002";

        // Корректные и намеренно ошибочные заявки.
        if (id % 10 == 1) {

            return new TransferRequest(
                    id,
                    from,
                    to,
                    -100
            );
        }

        if (id % 10 == 2) {

            return new TransferRequest(
                    id,
                    "9999999999",
                    to,
                    100
            );
        }

        if (id % 10 == 3) {

            return new TransferRequest(
                    id,
                    from,
                    to,
                    200_000
            );
        }

        return new TransferRequest(
                id,
                from,
                to,
                100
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
}
