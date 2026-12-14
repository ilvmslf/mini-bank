
package bank;

import bank.concurrency.ConcurrentBank;
import bank.concurrency.pool.AsyncBankReportService;
import bank.concurrency.pool.TransferResult;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;
import bank.domain.DebitAccount;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class AsyncBankReportTest {

    @Test
    void combinesStatisticsAndBankState()
            throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        try {
            List<BankAccount> accounts = List.of(
                    createAccount("1000000001"),
                    createAccount("1000000002"),
                    createAccount("1000000003"),
                    createAccount("1000000004"),
                    createAccount("1000000005")
            );

            ConcurrentBank bank =
                    new ConcurrentBank(accounts);

            Map<Long, TransferResult> results = Map.of(
                    1L, result(
                            1,
                            TransferResult.Status.SUCCESS
                    ),
                    2L, result(
                            2,
                            TransferResult.Status.REJECTED
                    ),
                    3L, result(
                            3,
                            TransferResult.Status.ERROR
                    )
            );

            AsyncBankReportService service =
                    new AsyncBankReportService(executor);

            AsyncBankReportService.Report report =
                    service.generate(
                            results,
                            bank,
                            500_000
                    ).get(
                            5,
                            TimeUnit.SECONDS
                    );

            assertTrue(report.isComplete());

            assertEquals(
                    3,
                    report.statistics().value().total()
            );

            assertEquals(
                    1,
                    report.statistics().value().successful()
            );

            assertEquals(
                    1,
                    report.statistics().value().rejected()
            );

            assertEquals(
                    1,
                    report.statistics().value().errors()
            );

            assertEquals(
                    500_000,
                    report.bank().value().totalBalance()
            );

            assertTrue(
                    report.bank().value().invariantOk()
            );

        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void statisticsFailureProducesIncompleteReport()
            throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        try {
            AsyncBankReportService service =
                    new AsyncBankReportService(executor);

            AsyncBankReportService.Report report =
                    service.generate(
                            () -> {
                                throw new IllegalStateException(
                                        "Statistics database unavailable"
                                );
                            },
                            () -> 500_000,
                            500_000
                    ).get(
                            5,
                            TimeUnit.SECONDS
                    );

            assertFalse(report.isComplete());

            assertFalse(
                    report.statistics().isAvailable()
            );

            assertTrue(
                    report.bank().isAvailable()
            );

            assertTrue(
                    report.statistics().error()
                            .contains(
                                    "Statistics database unavailable"
                            )
            );

            assertTrue(
                    report.format()
                            .contains("Statistics: UNAVAILABLE")
            );

        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void balanceFailureDoesNotProduceFakeZero()
            throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(2);

        try {
            AsyncBankReportService service =
                    new AsyncBankReportService(executor);

            Map<Long, TransferResult> results =
                    Map.of(
                            1L,
                            result(
                                    1,
                                    TransferResult.Status.SUCCESS
                            )
                    );

            AsyncBankReportService.Report report =
                    service.generate(
                            () -> results,
                            () -> {
                                throw new IllegalStateException(
                                        "Bank snapshot failed"
                                );
                            },
                            500_000
                    ).get(
                            5,
                            TimeUnit.SECONDS
                    );

            assertFalse(report.isComplete());

            assertTrue(
                    report.statistics().isAvailable()
            );

            assertFalse(
                    report.bank().isAvailable()
            );

            assertNull(
                    report.bank().value()
            );

            assertTrue(
                    report.format()
                            .contains("Bank total: UNAVAILABLE")
            );

            assertTrue(
                    report.bank().error()
                            .contains("Bank snapshot failed")
            );

        } finally {
            executor.shutdownNow();
        }
    }

    private TransferResult result(
            long id,
            TransferResult.Status status
    ) {
        return new TransferResult(
                id,
                status,
                "Test result"
        );
    }

    private BankAccount createAccount(
            String number
    ) {
        return new DebitAccount(
                new AccountNumber(number),
                "Test Client",
                100_000
        );
    }
}
