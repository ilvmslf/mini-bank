
package bank.concurrency.pool;

public record TransferResult(
        long requestId,
        Status status,
        String message
) {

    public enum Status {
        SUCCESS,
        REJECTED,
        ERROR
    }
}
