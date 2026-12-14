
package bank.concurrency.pool;

import bank.concurrency.ConcurrentBank;
import bank.domain.BankAccount;
import bank.domain.InsufficientFundsException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class BankTransferProcessor {

    private final ConcurrentBank bank;
    private final Map<String, BankAccount> accounts;

    public BankTransferProcessor(
            ConcurrentBank bank,
            List<BankAccount> accounts) {

        if (bank == null || accounts == null) {
            throw new IllegalArgumentException(
                    "Bank and accounts must not be null"
            );
        }

        this.bank = bank;
        this.accounts = new HashMap<>();

        for (BankAccount account : accounts) {
            this.accounts.put(
                    account.getId().value(),
                    account
            );
        }
    }

    public TransferResult process(
            TransferRequest request) {

        try {
            if (request == null) {
                throw new IllegalArgumentException(
                        "Request must not be null"
                );
            }

            if (!Double.isFinite(request.amount())
                    || request.amount() <= 0) {

                throw new IllegalArgumentException(
                        "Invalid transfer amount"
                );
            }

            BankAccount from =
                    accounts.get(request.fromAccount());

            BankAccount to =
                    accounts.get(request.toAccount());

            if (from == null || to == null) {
                throw new IllegalArgumentException(
                        "Account not found"
                );
            }

            bank.transfer(
                    from,
                    to,
                    request.amount()
            );

            return new TransferResult(
                    request.id(),
                    TransferResult.Status.SUCCESS,
                    "Transfer completed"
            );

        } catch (InsufficientFundsException
                 | IllegalArgumentException exception) {

            return new TransferResult(
                    request.id(),
                    TransferResult.Status.REJECTED,
                    exception.getMessage()
            );

        } catch (RuntimeException exception) {

            return new TransferResult(
                    request.id(),
                    TransferResult.Status.ERROR,
                    exception.toString()
            );
        }
    }
}
