
package bank.concurrency.pool;

import bank.concurrency.ConcurrentBank;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class ThreadPoolBankSimulation {

    private static final int REQUEST_COUNT = 1200;
    private static final int POOL_SIZE = 4;

    public static void main(String[] args)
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

        // Создаём пул из четырёх рабочих потоков.
        ExecutorService executor =
                Executors.newFixedThreadPool(POOL_SIZE);

        TransferDispatcher dispatcher =
                new TransferDispatcher(
                        executor,
                        processor
                );

        try {
            // Отправляем 1200 заявок.
            for (int i = 1; i <= REQUEST_COUNT; i++) {

                TransferRequest request =
                        createRequest(i);

                dispatcher.dispatch(request);
            }

        } finally {
            // После отправки запрещаем новые задачи.
            executor.shutdown();
        }

        // Ждём выполнения принятых задач.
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
                    "Executor did not finish in time"
            );
        }

        double finalTotal = bank.totalBalance();

        Map<Long, TransferResult> results =
                dispatcher.getResults();

        long success = results.values().stream()
                .filter(result ->
                        result.status()
                                == TransferResult.Status.SUCCESS
                )
                .count();

        long rejected = results.values().stream()
                .filter(result ->
                        result.status()
                                == TransferResult.Status.REJECTED
                )
                .count();

        long errors = results.values().stream()
                .filter(result ->
                        result.status()
                                == TransferResult.Status.ERROR
                )
                .count();

        System.out.println();
        System.out.println("=== DISPATCHER REPORT ===");

        System.out.println(
                "Received requests: " + dispatcher.getReceived()
        );

        System.out.println(
                "Submitted requests: " + dispatcher.getSubmitted()
        );

        System.out.println(
                "Completed requests: " + dispatcher.getCompleted()
        );

        System.out.println(
                "Stored results: " + results.size()
        );

        System.out.println("Success: " + success);
        System.out.println("Rejected: " + rejected);
        System.out.println("Errors: " + errors);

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
                        + (Double.compare(initialTotal, finalTotal) == 0
                        ? "OK"
                        : "BROKEN")
        );

        System.out.println(
                "Executor terminated: "
                        + executor.isTerminated()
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

    private static TransferRequest createRequest(int id) {

        String from =
                "100000000" + ((id % 5) + 1);

        String to =
                "100000000" + (((id + 1) % 5) + 1);

        // Намеренно ошибочные заявки.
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

        // Корректные, иногда повторяющиеся заявки.
        double amount = (id % 100) + 1;

        return new TransferRequest(
                id,
                from,
                to,
                amount
        );
    }
}
