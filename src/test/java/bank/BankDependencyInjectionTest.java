
package bank;

import bank.adapters.InMemoryAccountRepository;
import bank.api.AccountController;
import bank.application.AccountService;
import bank.application.TransferApplicationService;
import bank.application.dto.AccountDto;
import bank.domain.AccountNumber;
import bank.domain.DebitAccount;
import bank.ports.AccountRepository;

import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
public class BankDependencyInjectionTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private AccountRepository repository;

    @Autowired
    private AccountController controller;

    @Test
    void allRequiredBeansExist() {

        assertNotNull(
                context.getBean(
                        "bankService",
                        AccountService.class
                )
        );

        assertNotNull(
                context.getBean(
                        "transferService",
                        TransferApplicationService.class
                )
        );

        assertNotNull(repository);
        assertNotNull(controller);

        assertInstanceOf(
                InMemoryAccountRepository.class,
                repository
        );
    }

    @Test
    void controllerUsesInjectedBankService() {

        // Arrange
        AccountNumber number =
                new AccountNumber("1000000099");

        DebitAccount account =
                new DebitAccount(
                        number,
                        "Test Client",
                        1000
                );

        repository.save(account);

        // Act
        ResponseEntity<AccountDto> response =
                controller.getAccount(number.value());

        // Assert
        assertEquals(
                200,
                response.getStatusCode().value()
        );

        AccountDto dto = response.getBody();

        assertNotNull(dto);

        assertEquals(
                "1000000099",
                dto.number()
        );

        assertEquals(
                "Test Client",
                dto.owner()
        );

        assertEquals(
                1000.0,
                dto.balance()
        );
    }
}
