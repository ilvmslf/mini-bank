
package bank.concurrency.pool;

import bank.concurrency.ConcurrentBank;

import java.util.concurrent.atomic.AtomicInteger;

public class ScheduledBankMonitor implements Runnable {

    private final ConcurrentBank bank;
    private final TransferDispatcher dispatcher;
    private final double expectedTotal;

    private final AtomicInteger checks =
            new AtomicInteger();

    private final AtomicInteger violations =
            new AtomicInteger();

    public ScheduledBankMonitor(
            ConcurrentBank bank,
            TransferDispatcher dispatcher,
            double expectedTotal) {

        if (bank == null || dispatcher == null) {
            throw new IllegalArgumentException(
                    "Bank and dispatcher must not be null"
            );
        }

        this.bank = bank;
        this.dispatcher = dispatcher;
        this.expectedTotal = expectedTotal;
    }

    @Override
    public void run() {

        int received = dispatcher.getReceived();
        int submitted = dispatcher.getSubmitted();
        int completed = dispatcher.getCompleted();

        int pending = Math.max(
                0,
                submitted - completed
        );

        double total = bank.totalBalance();

        boolean invariantOk =
                Double.compare(total, expectedTotal) == 0;

        checks.incrementAndGet();

        if (!invariantOk) {
            violations.incrementAndGet();
        }

        System.out.println();
        System.out.println(
                "[MONITOR] received=" + received
                        + " completed=" + completed
                        + " pending=" + pending
        );

        System.out.printf(
                "[MONITOR] total=%.0f %s%n",
                total,
                invariantOk ? "OK" : "ERROR"
        );
    }

    public int getChecks() {
        return checks.get();
    }

    public int getViolations() {
        return violations.get();
    }
}
