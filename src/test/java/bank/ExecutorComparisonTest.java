
package bank;

import bank.concurrency.ConcurrentBank;
import bank.concurrency.pool.BankTransferProcessor;
import bank.concurrency.pool.TransferDispatcher;
import bank.concurrency.pool.TransferRequest;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class ExecutorComparisonTest {

    @Test
    void singleExecutorProcessesAllRequests()
            throws InterruptedException {

        checkExecutor(
                Executors.newSingleThreadExecutor(),
                1
        );
    }

    @Test
    void fixedExecutorProcessesAllRequests()
            throws InterruptedException {

        checkExecutor(
                Executors.newFixedThreadPool(4),
                4
        );
    }

    @Test
    void cachedExecutorProcessesAllRequests()
            throws InterruptedException {

        checkExecutor(
                Executors.newCachedThreadPool(),
                Integer.MAX_VALUE
        );
    }

    private void checkExecutor(
            ExecutorService executor,
            int maximumExpectedWorkers)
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

        double initialTotal =
                bank.totalBalance();

        TransferDispatcher dispatcher =
                new TransferDispatcher(
                        executor,
                        new BankTransferProcessor(
                                bank,
                                accounts
                        )
                );

        try {
            for (int id = 1; id <= 1200; id++) {

                double amount =
                        id % 10 == 0 ? -1 : 10;

                dispatcher.dispatch(
                        new TransferRequest(
                                id,
                                "1000000001",
                                "1000000002",
                                amount
                        )
                );
            }
        } finally {
            executor.shutdown();
        }

        assertTrue(
                executor.awaitTermination(
                        30,
                        TimeUnit.SECONDS
                )
        );

        assertEquals(
                1200,
                dispatcher.getReceived()
        );

        assertEquals(
                1200,
                dispatcher.getSubmitted()
        );

        assertEquals(
                1200,
                dispatcher.getCompleted()
        );

        assertEquals(
                1200,
                dispatcher.getResults().size()
        );

        assertEquals(
                0,
                dispatcher.getOutstanding()
        );

        assertTrue(
                dispatcher.getUniqueWorkerCount() >= 1
        );

        assertTrue(
                dispatcher.getUniqueWorkerCount()
                        <= maximumExpectedWorkers
        );

        assertEquals(
                initialTotal,
                bank.totalBalance()
        );

        assertTrue(
                executor.isTerminated()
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
