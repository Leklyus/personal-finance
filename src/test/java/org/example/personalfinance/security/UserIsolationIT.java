package org.example.personalfinance.security;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.importcsv.service.ImportService;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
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
 * Интеграционный тест изоляции данных по владению счётом (SPEC 4.1):
 * пользователь A не видит и не изменяет данные недоступных ему счетов.
 *
 * <p>Поднимает реальный PostgreSQL через Testcontainers и проверяет изоляцию
 * на уровне сервисов/репозиториев (запросы фильтруются по владению счётом).
 * Без доступного Docker тест пропускается.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@EnabledIf("dockerAvailable")
class UserIsolationIT {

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
    ImportService importService;
    @Autowired
    OperationService operationService;
    @Autowired
    OperationRepository operationRepository;
    @Autowired
    AccountService accountService;

    @Test
    void userAShouldNotSeeUserBOperations() {
        String suffix = UUID.randomUUID().toString();
        User userA = userRepository.save(user("a-" + suffix + "@example.com"));
        User userB = userRepository.save(user("b-" + suffix + "@example.com"));

        Account accountA = accountService.create(userA.getId(), "Кошелёк A", "CASH");
        Account accountB = accountService.create(userB.getId(), "Кошелёк B", "CASH");

        // Каждый пользователь импортирует выписку в свой счёт.
        importService.importCsv(userA.getId(), accountA.getId(), "a.csv",
                "date;amount;description\n2026-06-01;-180.00;Кофе\n");
        importService.importCsv(userB.getId(), accountB.getId(), "b.csv",
                "date;amount;description\n2026-06-01;-900.00;Секрет B\n");

        // A видит только операции доступных ему счетов.
        List<Operation> operationsOfA = operationService.findByUserIdAndAccount(userA.getId(), null);
        assertThat(operationsOfA).isNotEmpty();
        assertThat(operationsOfA).allSatisfy(op ->
                assertThat(op.getAccount().getId()).isEqualTo(accountA.getId()));
        assertThat(operationsOfA).extracting(Operation::getDescription)
                .contains("Кофе")
                .doesNotContain("Секрет B");

        // Через репозиторий данные недоступного счёта не читаются (фильтр по владению).
        List<Operation> rawOfA =
                operationRepository.findByUserIdAndAccountIdOrderByOperationDateDesc(userA.getId(), accountB.getId());
        assertThat(rawOfA).isEmpty();

        // Владение счётом проверяется: A не может читать/импортировать в счёт B.
        assertThat(accountService.findByIdAndUser(accountB.getId(), userA.getId())).isEmpty();
        assertThatThrownBy(() -> importService.importCsv(userA.getId(), accountB.getId(), "x.csv",
                "date;amount;description\n2026-06-02;-1.00;Чужое\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Счёт не найден");
    }

    private static User user(String email) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash("{noop}password");
        return u;
    }
}
