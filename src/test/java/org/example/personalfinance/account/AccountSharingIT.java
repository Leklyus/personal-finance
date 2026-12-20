package org.example.personalfinance.account;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.importcsv.service.ImportService;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.service.OperationService;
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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Совместное владение счётом на реальном PostgreSQL (SPEC 4.1, 4.3):
 * A делится счётом с B → B видит операции и импортирует; снятие владельца убирает
 * доступ; лимит — не более двух владельцев; делиться может только владелец.
 * Без доступного Docker тест пропускается.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@EnabledIf("dockerAvailable")
class AccountSharingIT {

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
    AccountService accountService;
    @Autowired
    ImportService importService;
    @Autowired
    OperationService operationService;

    @Test
    void secondOwnerSeesOperationsAndCanImport() {
        String suffix = UUID.randomUUID().toString();
        User userA = userRepository.save(user("share-a-" + suffix + "@example.com"));
        User userB = userRepository.save(user("share-b-" + suffix + "@example.com"));

        Account account = accountService.create(userA.getId(), "Общий кошелёк", "CASH");
        importService.importCsv(userA.getId(), account.getId(), "a.csv",
                "date;amount;description\n2026-06-01;-180.00;Кофе A\n");

        // До шеринга B не видит счёт A.
        assertThat(accountService.findByIdAndUser(account.getId(), userB.getId())).isEmpty();
        assertThat(operationService.findByUserIdAndAccount(userB.getId(), null)).isEmpty();

        // A делится счётом с B.
        accountService.share(account.getId(), userA.getId(), userB.getEmail());

        // B видит счёт и операции, импортированные A.
        assertThat(accountService.findByIdAndUser(account.getId(), userB.getId())).isPresent();
        List<Operation> forB = operationService.findByUserIdAndAccount(userB.getId(), null);
        assertThat(forB).extracting(Operation::getDescription).contains("Кофе A");

        // B может импортировать в общий счёт.
        importService.importCsv(userB.getId(), account.getId(), "b.csv",
                "date;amount;description\n2026-06-02;-50.00;Чай B\n");
        List<Operation> both = operationService.findByUserIdAndAccount(userA.getId(), null);
        assertThat(both).extracting(Operation::getDescription)
                .contains("Кофе A", "Чай B");
    }

    @Test
    void unshareRemovesAccess() {
        String suffix = UUID.randomUUID().toString();
        User userA = userRepository.save(user("unshare-a-" + suffix + "@example.com"));
        User userB = userRepository.save(user("unshare-b-" + suffix + "@example.com"));

        Account account = accountService.create(userA.getId(), "Общий", "CASH");
        accountService.share(account.getId(), userA.getId(), userB.getEmail());
        assertThat(accountService.findByIdAndUser(account.getId(), userB.getId())).isPresent();

        // A снимает B.
        accountService.unshare(account.getId(), userA.getId(), userB.getId());

        // B теряет доступ к счёту и его операциям.
        assertThat(accountService.findByIdAndUser(account.getId(), userB.getId())).isEmpty();
        assertThatThrownBy(() -> importService.importCsv(userB.getId(), account.getId(), "x.csv",
                "date;amount;description\n2026-06-02;-1.00;Нет доступа\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Счёт не найден");
    }

    @Test
    void ownerLimitIsTwoAndNonOwnerCannotShare() {
        String suffix = UUID.randomUUID().toString();
        User userA = userRepository.save(user("limit-a-" + suffix + "@example.com"));
        User userB = userRepository.save(user("limit-b-" + suffix + "@example.com"));
        User userC = userRepository.save(user("limit-c-" + suffix + "@example.com"));

        Account account = accountService.create(userA.getId(), "Лимит", "CASH");

        // Не владелец не может делиться.
        assertThatThrownBy(() -> accountService.share(account.getId(), userB.getId(), userC.getEmail()))
                .isInstanceOf(IllegalArgumentException.class);

        // Второй владелец добавляется.
        accountService.share(account.getId(), userA.getId(), userB.getEmail());

        // Третий владелец запрещён (лимит 2).
        assertThatThrownBy(() -> accountService.share(account.getId(), userA.getId(), userC.getEmail()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2");

        // Нельзя поделиться с самим собой.
        assertThatThrownBy(() -> accountService.share(account.getId(), userA.getId(), userA.getEmail()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static User user(String email) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash("{noop}password");
        return u;
    }
}
