package org.example.personalfinance.account;

import org.example.personalfinance.account.repository.AccountBalanceView;
import org.example.personalfinance.account.repository.AccountRepository;
import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.importcsv.service.ImportService;
import org.example.personalfinance.user.entity.User;
import org.example.personalfinance.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Остаток по счёту вычисляется как сумма операций (SPEC 4.3).
 * Проверяется на реальном PostgreSQL: без операций — 0, после импорта — сумма сумм.
 * Без доступного Docker тест пропускается.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@EnabledIf("dockerAvailable")
class AccountBalanceIT {

    static boolean dockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    @Container
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    UserRepository userRepository;
    @Autowired
    AccountRepository accountRepository;
    @Autowired
    AccountService accountService;
    @Autowired
    ImportService importService;

    @Test
    void balanceIsZeroWithoutOperationsAndSumOfAmountsAfterImport() {
        User user = userRepository.save(user("balance-" + UUID.randomUUID() + "@example.com"));
        Account account = accountRepository.save(account(user.getId(), "Кошелёк"));

        // Счёт без операций — остаток 0.
        List<AccountBalanceView> before = accountService.findWithBalanceByUserId(user.getId());
        assertThat(before).hasSize(1);
        assertThat(before.get(0).getBalance()).isEqualByComparingTo("0");

        // Импорт: +100000, -2500, -180.50 → остаток 97319.50.
        importService.importCsv(user.getId(), account.getId(), "op.csv",
                "date;amount;description\n"
                        + "2026-06-01;100000.00;Зарплата\n"
                        + "2026-06-02;-2500.00;Продукты\n"
                        + "2026-06-03;-180.50;Кофе\n");

        List<AccountBalanceView> after = accountService.findWithBalanceByUserId(user.getId());
        assertThat(after).hasSize(1);
        assertThat(after.get(0).getId()).isEqualTo(account.getId());
        assertThat(after.get(0).getBalance()).isEqualByComparingTo(new BigDecimal("97319.50"));
    }

    @Test
    void balanceIsScopedToCurrentUser() {
        User userA = userRepository.save(user("bal-a-" + UUID.randomUUID() + "@example.com"));
        User userB = userRepository.save(user("bal-b-" + UUID.randomUUID() + "@example.com"));
        Account accountA = accountRepository.save(account(userA.getId(), "A"));
        Account accountB = accountRepository.save(account(userB.getId(), "B"));

        importService.importCsv(userA.getId(), accountA.getId(), "a.csv",
                "date;amount;description\n2026-06-01;500.00;Доход A\n");
        importService.importCsv(userB.getId(), accountB.getId(), "b.csv",
                "date;amount;description\n2026-06-01;-9999.00;Расход B\n");

        List<AccountBalanceView> forA = accountService.findWithBalanceByUserId(userA.getId());
        assertThat(forA).hasSize(1);
        assertThat(forA.get(0).getBalance()).isEqualByComparingTo("500.00");
    }

    private static User user(String email) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash("{noop}password");
        return u;
    }

    private static Account account(Long userId, String name) {
        Account a = new Account();
        a.setUserId(userId);
        a.setName(name);
        a.setType("CASH");
        return a;
    }
}
