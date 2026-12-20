package org.example.personalfinance.importcsv;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.importcsv.service.ImportService;
import org.example.personalfinance.operation.entity.Operation;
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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Импортные сценарии, требующие реального хранилища (SPEC 4.6.2 п.7 и 4.7.2):
 * перевод из выписок по двум счетам и повторный импорт выписки по одному счёту.
 * Без доступного Docker тест пропускается.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@EnabledIf("dockerAvailable")
class ImportTransferIT {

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
    OperationRepository operationRepository;
    @Autowired
    ImportService importService;

    @Test
    void transferFromTwoFilesSurvivesReimportOfOneAccount() {
        User user = userRepository.save(user("transfer-" + UUID.randomUUID() + "@example.com"));
        Account wallet = accountService.create(user.getId(), "Кошелёк", "CASH");
        Account card = accountService.create(user.getId(), "Карта", "BANK");

        // Файл 1 — списание с кошелька; файл 2 — зачисление на карту (одна и та же сумма/дата).
        String fileWallet = "date;amount;description\n2026-06-01;-5000.00;Перевод на карту\n";
        String fileCard = "date;amount;description\n2026-06-01;5000.00;Перевод с кошелька\n";

        importService.importCsv(user.getId(), wallet.getId(), "wallet.csv", fileWallet);
        importService.importCsv(user.getId(), card.getId(), "card.csv", fileCard);

        List<Operation> afterBoth = operationRepository.findByUserIdOrderByOperationDateDesc(user.getId());
        assertThat(afterBoth).hasSize(2);
        assertThat(afterBoth).allSatisfy(op -> {
            assertThat(op.getType()).isEqualTo("TRANSFER");
            assertThat(op.getTransferGroupId()).isNotNull();
        });
        UUID groupId = afterBoth.get(0).getTransferGroupId();
        assertThat(afterBoth.get(1).getTransferGroupId()).isEqualTo(groupId);

        // Повторный импорт выписки по одному счёту: дублей нет, перевод остаётся TRANSFER.
        ImportService.ImportResult reimport =
                importService.importCsv(user.getId(), wallet.getId(), "wallet.csv", fileWallet);
        assertThat(reimport.added()).isZero();

        List<Operation> afterReimport = operationRepository.findByUserIdOrderByOperationDateDesc(user.getId());
        assertThat(afterReimport).hasSize(2);
        assertThat(afterReimport).allSatisfy(op -> {
            assertThat(op.getType()).isEqualTo("TRANSFER");
            assertThat(op.getTransferGroupId()).isNotNull();
        });
        assertThat(afterReimport.get(0).getTransferGroupId())
                .isEqualTo(afterReimport.get(1).getTransferGroupId());
    }

    @Test
    void twoIdenticalPurchasesInOneDayAreBothKeptAndReimportIsIdempotent() {
        User user = userRepository.save(user("coffee-" + UUID.randomUUID() + "@example.com"));
        Account account = accountService.create(user.getId(), "Кошелёк", "CASH");

        // Пример с кофе: две одинаковые покупки в один день — обе должны сохраниться.
        String csv = "date;amount;description\n"
                + "2026-06-01;-180.00;Кофе\n"
                + "2026-06-01;-180.00;Кофе\n";

        ImportService.ImportResult first = importService.importCsv(user.getId(), account.getId(), "coffee.csv", csv);
        assertThat(first.added()).isEqualTo(2);

        // Повторный импорт того же файла — идемпотентен.
        ImportService.ImportResult second = importService.importCsv(user.getId(), account.getId(), "coffee.csv", csv);
        assertThat(second.added()).isZero();
        assertThat(operationRepository.findByUserIdOrderByOperationDateDesc(user.getId())).hasSize(2);

        // Старая (неполная) выписка после новой не удаляет операции: 1 кофе не затирает 2.
        String olderCsv = "date;amount;description\n2026-06-01;-180.00;Кофе\n";
        ImportService.ImportResult older =
                importService.importCsv(user.getId(), account.getId(), "coffee-morning.csv", olderCsv);
        assertThat(older.added()).isZero();
        assertThat(operationRepository.findByUserIdOrderByOperationDateDesc(user.getId())).hasSize(2);
    }

    @Test
    void transferBetweenSharedAndPersonalAccountIsMatched() {
        String suffix = UUID.randomUUID().toString();
        User userA = userRepository.save(user("xfer-a-" + suffix + "@example.com"));
        User userB = userRepository.save(user("xfer-b-" + suffix + "@example.com"));

        // Общий счёт (A делится с B) и личный счёт B.
        Account shared = accountService.create(userA.getId(), "Общий", "CASH");
        accountService.share(shared.getId(), userA.getId(), userB.getEmail());
        Account personalB = accountService.create(userB.getId(), "Личный B", "BANK");

        // A импортирует списание с общего счёта, B — зачисление на личный.
        importService.importCsv(userA.getId(), shared.getId(), "shared.csv",
                "date;amount;description\n2026-06-01;-7000.00;Перевод себе\n");
        importService.importCsv(userB.getId(), personalB.getId(), "personal.csv",
                "date;amount;description\n2026-06-01;7000.00;Перевод от A\n");

        // B видит обе половины (общий счёт + свой личный) → перевод найден.
        List<Operation> forB = operationRepository.findByUserIdOrderByOperationDateDesc(userB.getId());
        assertThat(forB).hasSize(2);
        assertThat(forB).allSatisfy(op -> assertThat(op.getType()).isEqualTo("TRANSFER"));
        assertThat(forB.get(0).getTransferGroupId())
                .isEqualTo(forB.get(1).getTransferGroupId());
    }

    private static User user(String email) {
        User u = new User();
        u.setEmail(email);
        u.setPasswordHash("{noop}password");
        return u;
    }
}
