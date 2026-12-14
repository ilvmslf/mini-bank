
package bank;

import bank.concurrency.ConcurrentBank;
import bank.concurrency.pool.BankTransferProcessor;
import bank.concurrency.pool.FutureResultCollector;
import bank.concurrency.pool.TransferDispatcher;
import bank.concurrency.pool.TransferRequest;
import bank.concurrency.pool.TransferResult;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class TransferFutureTest {

    @Test
    void futuresReturnSuccessfulAndRejectedResults()
            throws InterruptedException {

        List<BankAccount> accounts = createAccounts();

        ConcurrentBank bank =
                new ConcurrentBank(accounts);

        double initialTotal = bank.totalBalance();

        ExecutorService executor =
                Executors.newFixedThreadPool(4);

        TransferDispatcher dispatcher =
                new TransferDispatcher(
                        executor,
                        new BankTransferProcessor(bank, accounts)
                );

        Map<Long, Future<TransferResult>> futures =
                new LinkedHashMap<>();

        try {
            for (long id = 1; id <= 1200; id++) {

                double amount =
                        id % 10 == 0 ? -100 : 10;

                TransferRequest request =
                        new TransferRequest(
                                id,
                                "1000000001",
                                "1000000002",
                                amount
                        );

                futures.put(
                        request.id(),
                        dispatcher.submit(request)
                );
            }

            executor.shutdown();

            FutureResultCollector collector =
                    new FutureResultCollector();

            Map<Long, TransferResult> results =
                    collector.collect(
                            futures,
                            10,
                            TimeUnit.SECONDS
                    );

            assertEquals(1200, results.size());

            assertEquals(
                    TransferResult.Status.SUCCESS,
                    results.get(1L).status()
            );

            assertEquals(
                    TransferResult.Status.REJECTED,
                    results.get(10L).status()
            );

            assertEquals(
                    1200,
                    results.values().stream()
                            .filter(result ->
                                    result.status()
                                            == TransferResult.Status.SUCCESS
                                            || result.status()
                                            == TransferResult.Status.REJECTED
                            )
                            .count()
            );

            assertTrue(
                    executor.awaitTermination(
                            10,
                            TimeUnit.SECONDS
                    )
            );

            assertEquals(
                    initialTotal,
                    bank.totalBalance()
            );

        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void executionExceptionBecomesErrorResult()
            throws InterruptedException {

        ExecutorService executor =
                Executors.newSingleThreadExecutor();

        try {
            Future<TransferResult> failedFuture =
                    executor.submit(() -> {
                        throw new IllegalStateException(
                                "Simulated technical failure"
                        );
                    });

            Map<Long, Future<TransferResult>> futures =
                    Map.of(99L, failedFuture);

            FutureResultCollector collector =
                    new FutureResultCollector();

            Map<Long, TransferResult> results =
                    collector.collect(
                            futures,
                            5,
                            TimeUnit.SECONDS
                    );

            assertEquals(
                    TransferResult.Status.ERROR,
                    results.get(99L).status()
            );

            assertTrue(
                    results.get(99L).message()
                            .contains("Simulated technical failure")
            );

        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void timeoutBecomesErrorResult()
            throws InterruptedException {

        ExecutorService executor =
                Executors.newSingleThreadExecutor();

        CountDownLatch gate =
                new CountDownLatch(1);

        try {
            Future<TransferResult> slowFuture =
                    executor.submit(() -> {

                        gate.await();

                        return new TransferResult(
                                100L,
                                TransferResult.Status.SUCCESS,
                                "Completed"
                        );
                    });

            FutureResultCollector collector =
                    new FutureResultCollector();

            Map<Long, TransferResult> results =
                    collector.collect(
                            Map.of(100L, slowFuture),
                            20,
                            TimeUnit.MILLISECONDS
                    );

            assertEquals(
                    TransferResult.Status.ERROR,
                    results.get(100L).status()
            );

            assertTrue(
                    results.get(100L).message()
                            .contains("timeout")
            );

            assertTrue(slowFuture.isCancelled());

        } finally {
            gate.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void interruptedCollectorStopsWaiting()
            throws InterruptedException {

        ExecutorService executor =
                Executors.newSingleThreadExecutor();

        CountDownLatch gate =
                new CountDownLatch(1);

        CountDownLatch started =
                new CountDownLatch(1);

        try {
            Future<TransferResult> future =
                    executor.submit(() -> {
                        gate.await();

                        return new TransferResult(
                                101L,
                                TransferResult.Status.SUCCESS,
                                "Completed"
                        );
                    });

            Thread collectorThread =
                    new Thread(() -> {

                        started.countDown();

                        FutureResultCollector collector =
                                new FutureResultCollector();

                        try {
                            collector.collect(
                                    Map.of(101L, future),
                                    30,
                                    TimeUnit.SECONDS
                            );

                            fail("Expected interruption");

                        } catch (InterruptedException exception) {

                            assertTrue(
                                    Thread.currentThread()
                                            .isInterrupted()
                            );
                        }
                    });

            collectorThread.start();

            assertTrue(
                    started.await(
                            5,
                            TimeUnit.SECONDS
                    )
            );

            collectorThread.interrupt();

            collectorThread.join(5000);

            assertFalse(collectorThread.isAlive());

        } finally {
            gate.countDown();
            executor.shutdownNow();
        }
    }

    private List<BankAccount> createAccounts() {

        return List.of(
                createAccount("1000000001"),
                createAccount("1000000002"),
                createAccount("1000000003"),
                createAccount("1000000004"),
                createAccount("1000000005")
        );
    }

    private BankAccount createAccount(String number) {

        return new DebitAccount(
                new AccountNumber(number),
                "Test Client",
                100_000
        );
    }
}
