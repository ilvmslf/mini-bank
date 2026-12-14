
package bank.concurrency.pool;

import bank.concurrency.ConcurrentBank;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class AsyncBankReportSimulation {

    private static final int REQUEST_COUNT = 1200;

    public static void main(String[] args)
            throws Exception {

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

        ExecutorService transferExecutor =
                Executors.newFixedThreadPool(4);

        TransferDispatcher dispatcher =
                new TransferDispatcher(
                        transferExecutor,
                        new BankTransferProcessor(
                                bank,
                                accounts
                        )
                );

        Map<Long, Future<TransferResult>> futures =
                new LinkedHashMap<>();

        Map<Long, TransferResult> results;

        try {
            for (int id = 1; id <= REQUEST_COUNT; id++) {

                TransferRequest request =
                        createRequest(id);

                futures.put(
                        request.id(),
                        dispatcher.submit(request)
                );
            }

            transferExecutor.shutdown();

            FutureResultCollector collector =
                    new FutureResultCollector();

            results = collector.collect(
                    futures,
                    30,
                    TimeUnit.SECONDS
            );

            if (!transferExecutor.awaitTermination(
                    30,
                    TimeUnit.SECONDS
            )) {
                throw new TimeoutException(
                        "Transfer executor did not terminate"
                );
            }

        } finally {
            transferExecutor.shutdownNow();
        }

        if (results.size() != REQUEST_COUNT
                || dispatcher.getCompleted() != REQUEST_COUNT) {

            throw new IllegalStateException(
                    "Not all requests completed"
            );
        }

        // Отдельный пул для расчёта отчёта.
        ExecutorService reportExecutor =
                Executors.newFixedThreadPool(2);

        try {
            AsyncBankReportService reportService =
                    new AsyncBankReportService(
                            reportExecutor
                    );

            AsyncBankReportService.Report report =
                    reportService.generate(
                            results,
                            bank,
                            initialTotal
                    ).get(
                            10,
                            TimeUnit.SECONDS
                    );

            System.out.println(report.format());

            System.out.println(
                    "Received: " + dispatcher.getReceived()
            );

            System.out.println(
                    "Submitted: " + dispatcher.getSubmitted()
            );

            System.out.println(
                    "Completed: " + dispatcher.getCompleted()
            );

            if (!report.isComplete()) {
                throw new IllegalStateException(
                        "Final report is incomplete"
                );
            }

            if (!report.bank().value().invariantOk()) {
                throw new IllegalStateException(
                        "Bank invariant broken"
                );
            }

        } finally {
            reportExecutor.shutdown();

            if (!reportExecutor.awaitTermination(
                    5,
                    TimeUnit.SECONDS
            )) {
                reportExecutor.shutdownNow();
            }
        }

        System.out.println(
                "Report executor stopped: "
                        + reportExecutor.isTerminated()
        );
    }

    private static TransferRequest createRequest(int id) {

        String from =
                "100000000" + ((id % 5) + 1);

        String to =
                "100000000" + (((id + 1) % 5) + 1);

        if (id % 12 == 0) {
            return new TransferRequest(
                    id, from, to, 0
            );
        }

        if (id % 12 == 1) {
            return new TransferRequest(
                    id, "9999999999", to, 500
            );
        }

        if (id % 12 == 2) {
            return new TransferRequest(
                    id, from, to, 200_000
            );
        }

        if (id % 12 == 3) {
            return new TransferRequest(
                    id, from, to, -100
            );
        }

        return new TransferRequest(
                id,
                from,
                to,
                (id % 100) + 1
        );
    }

    private static BankAccount createAccount(
            String number
    ) {
        return new DebitAccount(
                new AccountNumber(number),
                "Client",
                100_000
        );
    }
}
