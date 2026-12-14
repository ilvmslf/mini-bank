
package bank;

import bank.concurrency.ConcurrentBank;
import bank.concurrency.pool.BankTransferProcessor;
import bank.concurrency.pool.ScheduledBankMonitor;
import bank.concurrency.pool.TransferDispatcher;
import bank.concurrency.pool.TransferRequest;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class ScheduledBankMonitorTest {

    @Test
    void monitorRunsPeriodicallyAndStops()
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

        ExecutorService workerExecutor =
                Executors.newFixedThreadPool(2);

        ScheduledExecutorService scheduler =
                Executors.newSingleThreadScheduledExecutor();

        TransferDispatcher dispatcher =
                new TransferDispatcher(
                        workerExecutor,
                        new BankTransferProcessor(
                                bank,
                                accounts
                        )
                );

        ScheduledBankMonitor monitor =
                new ScheduledBankMonitor(
                        bank,
                        dispatcher,
                        bank.totalBalance()
                );

        CountDownLatch threeChecks =
                new CountDownLatch(3);

        ScheduledFuture<?> monitorTask = null;

        try {
            monitorTask =
                    scheduler.scheduleAtFixedRate(
                            () -> {
                                monitor.run();
                                threeChecks.countDown();
                            },
                            0,
                            50,
                            TimeUnit.MILLISECONDS
                    );

            for (int i = 1; i <= 100; i++) {
                dispatcher.dispatch(
                        new TransferRequest(
                                i,
                                "1000000001",
                                "1000000002",
                                10
                        )
                );
            }

            assertTrue(
                    threeChecks.await(
                            5,
                            TimeUnit.SECONDS
                    )
            );

        } finally {
            if (monitorTask != null) {
                monitorTask.cancel(false);
            }

            scheduler.shutdown();
            workerExecutor.shutdown();

            if (!scheduler.awaitTermination(
                    5,
                    TimeUnit.SECONDS
            )) {
                scheduler.shutdownNow();
            }

            if (!workerExecutor.awaitTermination(
                    5,
                    TimeUnit.SECONDS
            )) {
                workerExecutor.shutdownNow();
            }
        }

        assertNotNull(monitorTask);
        assertTrue(monitorTask.isCancelled());

        assertTrue(scheduler.isTerminated());
        assertTrue(workerExecutor.isTerminated());

        assertTrue(monitor.getChecks() >= 3);

        assertEquals(
                0,
                monitor.getViolations()
        );

        assertEquals(
                100,
                dispatcher.getCompleted()
        );

        assertEquals(
                500_000,
                bank.totalBalance()
        );
    }

    private BankAccount createAccount(
            String number) {

        return new DebitAccount(
                new AccountNumber(number),
                "Test Client",
                100_000
        );
    }
}
