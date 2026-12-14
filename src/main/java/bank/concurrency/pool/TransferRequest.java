
package bank.concurrency.pool;

public record TransferRequest(
        long id,
        String fromAccount,
        String toAccount,
        double amount
) {
}
