
package bank.concurrency.pool;

import bank.concurrency.ConcurrentBank;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

public class AsyncBankReportService {

    private final ExecutorService executor;

    public AsyncBankReportService(ExecutorService executor) {
        this.executor = Objects.requireNonNull(executor);
    }

    public record RequestStatistics(
            long total,
            long successful,
            long rejected,
            long errors
    ) {
    }

    public record BankSnapshot(
            double totalBalance,
            boolean invariantOk
    ) {
    }

    public record Section<T>(
            T value,
            String error
    ) {
        public boolean isAvailable() {
            return error == null;
        }
    }

    public record Report(
            Section<RequestStatistics> statistics,
            Section<BankSnapshot> bank
    ) {
        public boolean isComplete() {
            return statistics.isAvailable()
                    && bank.isAvailable();
        }

        public String format() {
            StringBuilder output = new StringBuilder();

            output.append("\n=== ASYNC BANK REPORT ===\n");

            output.append("Report status: ")
                    .append(isComplete()
                            ? "COMPLETE"
                            : "INCOMPLETE")
                    .append('\n');

            if (statistics.isAvailable()) {
                RequestStatistics stats = statistics.value();

                output.append("Total requests: ")
                        .append(stats.total()).append('\n');

                output.append("SUCCESS: ")
                        .append(stats.successful()).append('\n');

                output.append("REJECTED: ")
                        .append(stats.rejected()).append('\n');

                output.append("ERROR: ")
                        .append(stats.errors()).append('\n');
            } else {
                output.append("Statistics: UNAVAILABLE\n");

                output.append("Statistics error: ")
                        .append(statistics.error())
                        .append('\n');
            }

            if (bank.isAvailable()) {
                BankSnapshot snapshot = bank.value();

                output.append("Bank total: ")
                        .append(snapshot.totalBalance())
                        .append('\n');

                output.append("Bank invariant: ")
                        .append(snapshot.invariantOk()
                                ? "OK"
                                : "BROKEN")
                        .append('\n');
            } else {
                output.append("Bank total: UNAVAILABLE\n");

                output.append("Bank error: ")
                        .append(bank.error())
                        .append('\n');
            }

            return output.toString();
        }
    }

    public CompletableFuture<Report> generate(
            Map<Long, TransferResult> results,
            ConcurrentBank bank,
            double expectedTotal
    ) {
        Objects.requireNonNull(bank);

        return generate(
                () -> results,
                bank::totalBalance,
                expectedTotal
        );
    }

    /*
     * Дополнительный вариант нужен для тестирования
     * технических сбоев каждого источника данных.
     */
    public CompletableFuture<Report> generate(
            Supplier<Map<Long, TransferResult>> resultSource,
            DoubleSupplier balanceSource,
            double expectedTotal
    ) {
        Objects.requireNonNull(resultSource);
        Objects.requireNonNull(balanceSource);

        // Первая независимая асинхронная операция.
        CompletableFuture<Section<RequestStatistics>>
                statisticsFuture =
                CompletableFuture.supplyAsync(
                        () -> calculateStatistics(
                                resultSource.get()
                        ),
                        executor
                ).handle((statistics, error) ->
                        new Section<>(
                                statistics,
                                error == null
                                        ? null
                                        : getErrorMessage(error)
                        )
                );

        // Вторая независимая асинхронная операция.
        CompletableFuture<Section<BankSnapshot>>
                bankFuture =
                CompletableFuture.supplyAsync(
                        () -> {
                            double actualTotal =
                                    balanceSource.getAsDouble();

                            if (!Double.isFinite(actualTotal)) {
                                throw new IllegalStateException(
                                        "Invalid bank balance"
                                );
                            }

                            boolean invariantOk =
                                    Double.compare(
                                            expectedTotal,
                                            actualTotal
                                    ) == 0;

                            return new BankSnapshot(
                                    actualTotal,
                                    invariantOk
                            );
                        },
                        executor
                ).handle((snapshot, error) ->
                        new Section<>(
                                snapshot,
                                error == null
                                        ? null
                                        : getErrorMessage(error)
                        )
                );

        // Объединяем независимо полученные части.
        return statisticsFuture.thenCombineAsync(
                bankFuture,
                Report::new,
                executor
        );
    }

    private RequestStatistics calculateStatistics(
            Map<Long, TransferResult> results
    ) {
        Objects.requireNonNull(
                results,
                "Request results are unavailable"
        );

        long successful = 0;
        long rejected = 0;
        long errors = 0;

        for (TransferResult result : results.values()) {
            if (result == null) {
                throw new IllegalStateException(
                        "Null transfer result"
                );
            }

            switch (result.status()) {
                case SUCCESS -> successful++;
                case REJECTED -> rejected++;
                case ERROR -> errors++;
            }
        }

        return new RequestStatistics(
                results.size(),
                successful,
                rejected,
                errors
        );
    }

    private static String getErrorMessage(
            Throwable throwable
    ) {
        Throwable cause = throwable;

        while (cause.getCause() != null) {
            cause = cause.getCause();
        }

        return cause.toString();
    }
}
