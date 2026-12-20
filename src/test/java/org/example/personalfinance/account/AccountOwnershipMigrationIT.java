package org.example.personalfinance.account;

import org.example.personalfinance.account.repository.AccountOwnerRepository;
import org.example.personalfinance.account.repository.AccountRepository;
import org.example.personalfinance.operation.repository.OperationRepository;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Проверка сохранности данных при миграции на совместное владение (SPEC §6,
 * план §9): changeset {@code 018-backfill-account-owners} переносит существующего
 * владельца каждого счёта в {@code account_owners} до удаления {@code accounts.user_id}.
 *
 * <p>После полного прогона changelog на чистой БД каждый счёт (в т.ч. из seed) имеет
 * владельца, а операции остаются доступны своему владельцу.
 * Без доступного Docker тест пропускается.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@EnabledIf("dockerAvailable")
class AccountOwnershipMigrationIT {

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
    AccountOwnerRepository accountOwnerRepository;
    @Autowired
    OperationRepository operationRepository;

    @Test
    void everyAccountHasAtLeastOneOwnerAfterMigration() {
        // Схема — результат полного прогона changelog (включая 017–020 и seed).
        var accounts = accountRepository.findAll();
        assertThat(accounts).isNotEmpty();

        for (var account : accounts) {
            assertThat(accountOwnerRepository.countByAccountId(account.getId()))
                    .as("счёт %s должен иметь хотя бы одного владельца после backfill", account.getId())
                    .isGreaterThanOrEqualTo(1);
        }
    }

    @Test
    void seededOperationsRemainAccessibleToTheirOwner() {
        // Seed создаёт user1@example.com с операциями и счетами до 019/020.
        User user1 = userRepository.findByEmail("user1@example.com").orElseThrow();

        // Владелец видит свои счета и операции — данные не потеряны при миграции.
        var accounts = accountRepository.findAccessibleByUserId(user1.getId());
        assertThat(accounts).isNotEmpty();
        assertThat(operationRepository.findByUserIdOrderByOperationDateDesc(user1.getId())).isNotEmpty();
    }
}
