package org.example.personalfinance.report;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.repository.AccountRepository;
import org.example.personalfinance.category.entity.Category;
import org.example.personalfinance.category.repository.CategoryRepository;
import org.example.personalfinance.importcsv.service.ImportService;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.operation.service.OperationService;
import org.example.personalfinance.report.service.MonthlyReportService;
import org.example.personalfinance.report.service.MonthlyReportService.MonthlyReport;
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
 * Месячный отчёт на реальном PostgreSQL (SPEC 4.9):
 * <ul>
 *   <li>переводы не попадают в доходы/расходы отчёта;</li>
 *   <li>категория, назначенная отдельной операции после импорта, попадает в разбивку,
 *       а операции без категории показываются строкой «Без категории».</li>
 * </ul>
 * Без доступного Docker тест пропускается.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@EnabledIf("dockerAvailable")
class MonthlyReportIT {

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
    CategoryRepository categoryRepository;
    @Autowired
    OperationRepository operationRepository;
    @Autowired
    ImportService importService;
    @Autowired
    OperationService operationService;
    @Autowired
    MonthlyReportService monthlyReportService;

    @Test
    void transfersAreExcludedFromMonthlyReport() {
        User user = userRepository.save(user("report-transfer-" + UUID.randomUUID() + "@example.com"));
        Account wallet = accountRepository.save(account(user.getId(), "Кошелёк"));
        Account card = accountRepository.save(account(user.getId(), "Карта"));

        // Перевод между своими счетами: списание с кошелька и зачисление на карту.
        importService.importCsv(user.getId(), wallet.getId(), "wallet.csv",
                "date;amount;description\n2026-06-01;-5000.00;Перевод на карту\n");
        importService.importCsv(user.getId(), card.getId(), "card.csv",
                "date;amount;description\n2026-06-01;5000.00;Перевод с кошелька\n");

        // Обе половины распознаны как перевод и потому не являются доходом/расходом.
        List<Operation> operations = operationRepository.findByUserIdOrderByOperationDateDesc(user.getId());
        assertThat(operations).hasSize(2);
        assertThat(operations).allSatisfy(op -> assertThat(op.getType()).isEqualTo("TRANSFER"));

        MonthlyReport report = monthlyReportService.generate(user.getId(), "2026-06");

        assertThat(report.totalIncome()).isEqualByComparingTo("0");
        assertThat(report.totalExpense()).isEqualByComparingTo("0");
        assertThat(report.balance()).isEqualByComparingTo("0");
        assertThat(report.incomeBreakdown()).isEmpty();
        assertThat(report.expenseBreakdown()).isEmpty();
    }

    @Test
    void categoryAssignedToSingleOperationAppearsInBreakdown() {
        User user = userRepository.save(user("report-category-" + UUID.randomUUID() + "@example.com"));
        Account account = accountRepository.save(account(user.getId(), "Кошелёк"));

        // В одном файле разнородные операции: зарплата (доход) и кофе (расход).
        // При импорте категория не задаётся — обе операции без категории.
        importService.importCsv(user.getId(), account.getId(), "mixed.csv",
                "date;amount;description\n"
                        + "2026-06-05;100000.00;Зарплата\n"
                        + "2026-06-06;-180.00;Кофе\n");

        Category coffee = new Category();
        coffee.setUserId(user.getId());
        coffee.setName("Продукты");
        coffee = categoryRepository.save(coffee);

        // Размечаем только отдельную операцию — кофе, а не весь файл.
        Operation coffeeOperation = operationRepository
                .findByUserIdOrderByOperationDateDesc(user.getId()).stream()
                .filter(op -> "Кофе".equals(op.getDescription()))
                .findFirst()
                .orElseThrow();
        operationService.updateCategoryAndDescription(
                coffeeOperation.getId(), user.getId(), coffee.getId(), null);

        MonthlyReport report = monthlyReportService.generate(user.getId(), "2026-06");

        assertThat(report.totalIncome()).isEqualByComparingTo("100000.00");
        assertThat(report.totalExpense()).isEqualByComparingTo("180.00");
        assertThat(report.balance()).isEqualByComparingTo("99820.00");

        // Расход размеченной операции попадает в свою категорию.
        assertThat(report.expenseBreakdown()).hasSize(1);
        assertThat(report.expenseBreakdown().getFirst().categoryName()).isEqualTo("Продукты");
        assertThat(report.expenseBreakdown().getFirst().total()).isEqualByComparingTo("180.00");
        assertThat(report.expenseBreakdown().getFirst().count()).isEqualTo(1);

        // Неразименованная зарплата показывается отдельной строкой «Без категории».
        assertThat(report.incomeBreakdown()).hasSize(1);
        assertThat(report.incomeBreakdown().getFirst().categoryName()).isEqualTo("Без категории");
        assertThat(report.incomeBreakdown().getFirst().total()).isEqualByComparingTo("100000.00");
        assertThat(report.incomeBreakdown().getFirst().count()).isEqualTo(1);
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
