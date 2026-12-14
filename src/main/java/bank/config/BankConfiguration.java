
package bank.config;

import bank.adapters.ConsoleNotificationAdapter;
import bank.adapters.InMemoryAccountRepository;
import bank.application.AccountService;
import bank.application.TransferApplicationService;
import bank.domain.CommissionPolicy;
import bank.ports.AccountRepository;
import bank.ports.NotificationService;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BankConfiguration {

    @Bean
    public AccountRepository accountRepository() {
        return new InMemoryAccountRepository();
    }

    @Bean(name = "bankService")
    public AccountService bankService(
            AccountRepository accountRepository) {

        return new AccountService(accountRepository);
    }

    @Bean
    public CommissionPolicy commissionPolicy() {
        return amount -> 0.0;
    }

    @Bean
    public NotificationService notificationService() {
        return new ConsoleNotificationAdapter();
    }

    @Bean(name = "transferService")
    public TransferApplicationService transferService(
            AccountRepository accountRepository,
            CommissionPolicy commissionPolicy,
            NotificationService notificationService) {

        return new TransferApplicationService(
                accountRepository,
                commissionPolicy,
                notificationService
        );
    }
}
