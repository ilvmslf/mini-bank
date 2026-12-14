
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class FinalBankSimulation {

    private static final int REQUEST_COUNT = 1200;
    private static final int WORKERS = 4;
    private static final int QUEUE_CAPACITY = 8;

    public record FinalReport(
            int received,
            int accepted,
            int completed,
            int successful,
            int businessRejected,
            int technicalErrors,
            int overloadRejected,
            double initialTotal,
            double finalTotal,
            int monitorChecks,
            int monitorViolations,
            boolean workerStopped,
            boolean schedulerStopped,
            boolean reportExecutorStopped,
            boolean reportComplete
    ) {
        public boolean allRequestsAccounted() {
            return received == successful
                    + businessRejected
                    + technicalErrors
                    + overloadRejected;
        }

        public boolean invariantOk() {
            return Double.compare(
                    initialTotal,
                    finalTotal
            ) == 0;
        }

        public boolean allExecutorsStopped() {
            return workerStopped
                    && schedulerStopped
                    && reportExecutorStopped;
        }
    }

    public static void main(String[] args)
            throws Exception {

        FinalReport report = runExperiment();

        System.out.println();
        System.out.println("=== FINAL BANK REPORT ===");

        System.out.println("Received: " + report.received());
        System.out.println("Accepted: " + report.accepted());
        System.out.println("Completed: " + report.completed());

        System.out.println("SUCCESS: " + report.successful());
        System.out.println("BUSINESS REJECTED: "
                + report.businessRejected());
        System.out.println("ERROR: "
                + report.technicalErrors());
        System.out.println("OVERLOAD: "
                + report.overloadRejected());

        System.out.printf("Initial total: %.0f%n",
                report.initialTotal());
        System.out.printf("Final total: %.0f%n",
                report.finalTotal());

        System.out.println("Bank invariant: "
                + (report.invariantOk() ? "OK" : "BROKEN"));

        System.out.println("Monitor checks: "
                + report.monitorChecks());
        System.out.println("Monitor violations: "
                + report.monitorViolations());

        System.out.println("All requests accounted: "
                + report.allRequestsAccounted());
        System.out.println("Async report complete: "
                + report.reportComplete());
        System.out.println("All executors stopped: "
                + report.allExecutorsStopped());

        if (!report.allRequestsAccounted()
                || !report.invariantOk()
                || !report.allExecutorsStopped()
                || !report.reportComplete()) {

            throw new IllegalStateException(
                    "Final bank verification failed"
            );
        }
    }

    public static FinalReport runExperiment()
            throws Exception {

        List<BankAccount> accounts = List.of(
                createAccount("1000000001"),
                createAccount("1000000002"),
                createAccount("1000000003"),
                createAccount("1000000004"),
                createAccount("1000000005")
        );

        ConcurrentBank bank = new ConcurrentBank(accounts);
        double initialTotal = bank.totalBalance();

        ThreadPoolExecutor workerExecutor =
                new ThreadPoolExecutor(
                        WORKERS,
                        WORKERS,
                        0,
                        TimeUnit.MILLISECONDS,
                        new ArrayBlockingQueue<>(QUEUE_CAPACITY),
                        new ThreadPoolExecutor.AbortPolicy()
                );

        TransferDispatcher dispatcher =
                new TransferDispatcher(
                        workerExecutor,
                        new BankTransferProcessor(bank, accounts)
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

        Map<Long, TransferResult> overloadResults =
                new LinkedHashMap<>();

        CountDownLatch workersReady =
                new CountDownLatch(WORKERS);

        CountDownLatch releaseWorkers =
                new CountDownLatch(1);

        Map<Long, TransferResult> acceptedResults;

        try {
            // Для воспроизводимой перегрузки
            // временно занимаем все четыре потока.
            for (int i = 0; i < WORKERS; i++) {

                workerExecutor.execute(() -> {
                    workersReady.countDown();

                    try {
                        releaseWorkers.await();
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                    }
                });
            }

            if (!workersReady.await(
                    5, TimeUnit.SECONDS)) {

                throw new IllegalStateException(
                        "Workers did not start"
                );
            }

            // Подаём банковские заявки.
            for (int id = 1; id <= REQUEST_COUNT; id++) {

                TransferRequest request =
                        createRequest(id);

                try {
                    Future<TransferResult> future =
                            dispatcher.submit(request);

                    futures.put(request.id(), future);

                } catch (RejectedExecutionException exception) {

                    // Отдельно фиксируем перегрузку.
                    overloadResults.put(
                            request.id(),
                            new TransferResult(
                                    request.id(),
                                    TransferResult.Status.REJECTED,
                                    "OVERLOAD: queue full"
                            )
                    );
                }
            }

        } finally {
            // В любом случае освобождаем workers
            // и прекращаем приём новых задач.
            releaseWorkers.countDown();
            workerExecutor.shutdown();
        }

        try {
            if (!workerExecutor.awaitTermination(
                    15, TimeUnit.SECONDS)) {

                throw new IllegalStateException(
                        "Worker executor timeout"
                );
            }

            // После окончания работы получаем
            // результаты всех принятых заявок.
            FutureResultCollector collector =
                    new FutureResultCollector();

            acceptedResults = collector.collect(
                    futures,
                    5,
                    TimeUnit.SECONDS
            );

        } finally {
            if (!workerExecutor.isTerminated()) {
                workerExecutor.shutdownNow();
            }

            // Отменяем периодическую задачу.
            monitorTask.cancel(false);

            // Завершаем scheduler.
            scheduler.shutdown();

            if (!scheduler.awaitTermination(
                    5, TimeUnit.SECONDS)) {

                scheduler.shutdownNow();
            }
        }

        if (acceptedResults.size() != futures.size()) {
            throw new IllegalStateException(
                    "Missing accepted request results"
            );
        }

        // Формируем асинхронный итоговый отчёт.
        ExecutorService reportExecutor =
                Executors.newFixedThreadPool(2);

        AsyncBankReportService.Report asyncReport;

        try {
            AsyncBankReportService reportService =
                    new AsyncBankReportService(reportExecutor);

            asyncReport = reportService.generate(
                    acceptedResults,
                    bank,
                    initialTotal
            ).get(10, TimeUnit.SECONDS);

        } finally {
            reportExecutor.shutdown();

            if (!reportExecutor.awaitTermination(
                    5, TimeUnit.SECONDS)) {

                reportExecutor.shutdownNow();
            }
        }

        System.out.println(asyncReport.format());

        if (!asyncReport.isComplete()) {
            throw new IllegalStateException(
                    "Asynchronous report is incomplete"
            );
        }

        // Подсчитываем банковские результаты.
        int successful = 0;
        int businessRejected = 0;
        int technicalErrors = 0;

        for (TransferResult result : acceptedResults.values()) {
            switch (result.status()) {
                case SUCCESS -> successful++;
                case REJECTED -> businessRejected++;
                case ERROR -> technicalErrors++;
            }
        }

        int received = dispatcher.getReceived();
        int accepted = dispatcher.getSubmitted();
        int completed = dispatcher.getCompleted();
        int overloadRejected = overloadResults.size();

        double finalTotal = bank.totalBalance();

        FinalReport report = new FinalReport(
                received,
                accepted,
                completed,
                successful,
                businessRejected,
                technicalErrors,
                overloadRejected,
                initialTotal,
                finalTotal,
                monitor.getChecks(),
                monitor.getViolations(),
                workerExecutor.isTerminated(),
                scheduler.isTerminated(),
                reportExecutor.isTerminated(),
                asyncReport.isComplete()
        );

        if (received != REQUEST_COUNT
                || accepted != completed
                || accepted != acceptedResults.size()
                || !report.allRequestsAccounted()
                || !report.invariantOk()
                || !report.allExecutorsStopped()) {

            throw new IllegalStateException(
                    "Final verification failed"
            );
        }

        return report;
    }

    private static TransferRequest createRequest(int id) {

        if (id % 10 == 1) {
            return new TransferRequest(
                    id, "1000000001", "1000000002", -100
            );
        }

        if (id % 10 == 2) {
            return new TransferRequest(
                    id, "9999999999", "1000000002", 100
            );
        }

        if (id % 10 == 3) {
            return new TransferRequest(
                    id, "1000000001", "1000000002", 200_000
            );
        }

        return new TransferRequest(
                id,
                "1000000001",
                "1000000002",
                100
        );
    }

    private static BankAccount createAccount(String number) {

        return new DebitAccount(
                new AccountNumber(number),
                "Client",
                100_000
        );
    }
}
