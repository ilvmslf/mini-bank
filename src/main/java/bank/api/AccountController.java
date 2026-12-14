
package bank.api;

import bank.application.AccountService;
import bank.application.dto.AccountDto;
import bank.application.mapper.AccountMapper;
import bank.domain.AccountNumber;
import bank.domain.BankAccount;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService bankService;

    public AccountController(AccountService bankService) {
        this.bankService = bankService;
    }

    @GetMapping("/{number}")
    public ResponseEntity<AccountDto> getAccount(
            @PathVariable String number) {

        AccountNumber accountNumber =
                new AccountNumber(number);

        Optional<BankAccount> account =
                bankService.find(accountNumber);

        return account
                .map(AccountMapper::fromDomain)
                .map(ResponseEntity::ok)
                .orElseGet(
                        () -> ResponseEntity.notFound().build()
                );
    }
}
