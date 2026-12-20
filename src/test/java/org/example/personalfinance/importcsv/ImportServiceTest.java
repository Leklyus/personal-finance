package org.example.personalfinance.importcsv;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.repository.AccountRepository;
import org.example.personalfinance.importcsv.entity.ImportBatch;
import org.example.personalfinance.importcsv.parser.CsvParser;
import org.example.personalfinance.importcsv.repository.ImportBatchRepository;
import org.example.personalfinance.importcsv.service.DayLock;
import org.example.personalfinance.importcsv.service.ImportService;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.transfer.service.TransferMatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImportServiceTest {

    private final Long userId = 1L;
    private final Long accountId = 10L;

    private ImportBatchRepository importBatchRepository;
    private OperationRepository operationRepository;
    private AccountRepository accountRepository;
    private TransferMatcher transferMatcher;
    private DayLock dayLock;
    private ImportService importService;

    /**
     * Существующие операции по дням, накапливаются вызовами givenExisting.
     */
    private final java.util.Map<LocalDate, List<Operation>> existingByDate = new java.util.HashMap<>();

    @BeforeEach
    void setUp() {
        importBatchRepository = Mockito.mock(ImportBatchRepository.class);
        operationRepository = Mockito.mock(OperationRepository.class);
        accountRepository = Mockito.mock(AccountRepository.class);
        transferMatcher = Mockito.mock(TransferMatcher.class);
        dayLock = Mockito.mock(DayLock.class);

        importService = new ImportService(importBatchRepository, operationRepository,
                accountRepository, transferMatcher, dayLock);

        Mockito.when(accountRepository.findByIdAndUserId(accountId, userId))
                .thenReturn(Optional.of(new Account()));
        Mockito.when(importBatchRepository.save(Mockito.any(ImportBatch.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        Mockito.when(operationRepository.findByAccountAndDate(Mockito.eq(userId), Mockito.eq(accountId), Mockito.any()))
                .thenAnswer(inv -> {
                    LocalDate day = inv.getArgument(2);
                    return existingByDate.getOrDefault(day, List.of());
                });
    }

    // ---------- CsvParser ----------

    @Test
    void shouldParseValidCsvHeader() {
        assertThat(CsvParser.isValidHeader("date;amount;description")).isTrue();
        assertThat(CsvParser.isValidHeader("wrong;header")).isFalse();
    }

    @Test
    void shouldRejectEmptyFile() {
        assertThatThrownBy(() -> CsvParser.parse(""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldParseValidRows() {
        String csv = "date;amount;description\n2026-01-01;-100.00;Кофе\n2026-01-01;+50.00;Кэшбэк\n";
        CsvParser.ParseResult result = CsvParser.parse(csv);
        assertThat(result.errorRows()).isZero();
        assertThat(result.validDays()).containsKey(LocalDate.of(2026, 1, 1));
        assertThat(result.validDays().get(LocalDate.of(2026, 1, 1))).hasSize(2);
    }

    @Test
    void invalidRowMakesWholeDayInvalid() {
        String csv = "date;amount;description\n2026-01-01;-100.00;Кофе\n2026-01-01;abc;Плохо\n";
        CsvParser.ParseResult result = CsvParser.parse(csv);
        assertThat(result.validDays()).isEmpty();
        assertThat(result.errorRows()).isEqualTo(2);
    }

    // ---------- Слияние (union) дня ----------

    @Test
    void oldStatementDoesNotDeleteNewOperations() {
        // В БД уже лежат 3 кофе (вечерняя выписка).
        givenExisting("2026-06-01", "-180.00", "Кофе", 3);

        // Импортируем утреннюю выписку с 2 кофе за тот же день.
        String csv = "date;amount;description\n2026-06-01;-180.00;Кофе\n2026-06-01;-180.00;Кофе\n";
        ImportService.ImportResult result = importService.importCsv(userId, accountId, "morning.csv", csv);

        // Ничего не добавляется, существующие операции не удаляются.
        assertThat(result.added()).isZero();
        assertThat(result.touchedDays()).isZero();
        Mockito.verify(operationRepository, Mockito.never()).deleteAll(Mockito.any());
    }

    @Test
    void newerStatementAddsMissingOperations() {
        // В БД уже лежат 2 кофе (утренняя выписка).
        givenExisting("2026-06-01", "-180.00", "Кофе", 2);

        // Импортируем вечернюю выписку с 3 кофе.
        String csv = "date;amount;description\n" +
                "2026-06-01;-180.00;Кофе\n2026-06-01;-180.00;Кофе\n2026-06-01;-180.00;Кофе\n";
        ImportService.ImportResult result = importService.importCsv(userId, accountId, "evening.csv", csv);

        // Добавляется ровно одна недостающая копия.
        assertThat(result.added()).isEqualTo(1);
        assertThat(result.touchedDays()).isEqualTo(1);
    }

    @Test
    void annualCoffeeStatementAddsMissingCopiesMonthByMonth() {
        // Годовая выписка: по 2 кофе первого числа каждого месяца уже в БД (утренняя выписка).
        for (int month = 1; month <= 12; month++) {
            givenExisting(String.format("2026-%02d-01", month), "-180.00", "Кофе", 2);
        }

        // Импортируем вечернюю годовую выписку: по 3 кофе первого числа каждого месяца.
        StringBuilder csv = new StringBuilder("date;amount;description\n");
        for (int month = 1; month <= 12; month++) {
            for (int i = 0; i < 3; i++) {
                csv.append(String.format("2026-%02d-01;-180.00;Кофе\n", month));
            }
        }

        ImportService.ImportResult result = importService.importCsv(
                userId, accountId, "annual-evening.csv", csv.toString());

        // За каждый из 12 месяцев добавляется ровно одна недостающая копия.
        assertThat(result.added()).isEqualTo(12);
        assertThat(result.touchedDays()).isEqualTo(12);
        // Ничего не удаляется — слияние дня работает на всём годовом периоде.
        Mockito.verify(operationRepository, Mockito.never()).deleteAll(Mockito.any());
    }

    @Test
    void olderAnnualCoffeeStatementDoesNotDeleteNewerOperations() {
        // В БД — вечерняя годовая выписка: по 3 кофе первого числа каждого месяца.
        for (int month = 1; month <= 12; month++) {
            givenExisting(String.format("2026-%02d-01", month), "-180.00", "Кофе", 3);
        }

        // Импортируем более старую (неполную) утреннюю выписку: по 2 кофе первого числа.
        StringBuilder csv = new StringBuilder("date;amount;description\n");
        for (int month = 1; month <= 12; month++) {
            for (int i = 0; i < 2; i++) {
                csv.append(String.format("2026-%02d-01;-180.00;Кофе\n", month));
            }
        }

        ImportService.ImportResult result = importService.importCsv(
                userId, accountId, "annual-morning.csv", csv.toString());

        // Ничего не добавляется и ничего не удаляется: третья операция каждого месяца сохраняется.
        assertThat(result.added()).isZero();
        assertThat(result.touchedDays()).isZero();
        Mockito.verify(operationRepository, Mockito.never()).deleteAll(Mockito.any());
    }

    @Test
    void reimportOfSameFileIsIdempotent() {
        givenExisting("2026-06-01", "-180.00", "Кофе", 2);
        givenExisting("2026-06-01", "-50.00", "Чай", 1);

        String csv = "date;amount;description\n" +
                "2026-06-01;-180.00;Кофе\n2026-06-01;-180.00;Кофе\n2026-06-01;-50.00;Чай\n";
        ImportService.ImportResult result = importService.importCsv(userId, accountId, "same.csv", csv);

        assertThat(result.added()).isZero();
        assertThat(result.touchedDays()).isZero();
    }

    @Test
    void importIntoEmptyDayInsertsAllRows() {
        givenExisting("2026-06-01", "-180.00", "Кофе", 0);

        String csv = "date;amount;description\n" +
                "2026-06-01;-180.00;Кофе\n2026-06-01;-180.00;Кофе\n";
        ImportService.ImportResult result = importService.importCsv(userId, accountId, "new.csv", csv);

        assertThat(result.added()).isEqualTo(2);
        assertThat(result.touchedDays()).isEqualTo(1);
    }

    @Test
    void amountScaleIsNormalizedForMatching() {
        // В БД сумма записана как -180.00, в файле — как -180.0: это одна и та же операция.
        givenExisting("2026-06-01", "-180.00", "Кофе", 1);

        String csv = "date;amount;description\n2026-06-01;-180.0;Кофе\n";
        ImportService.ImportResult result = importService.importCsv(userId, accountId, "scale.csv", csv);

        assertThat(result.added()).isZero();
    }

    @Test
    void newOperationsHaveNoCategoryAndCorrectSign() {
        givenExisting("2026-06-01", "-180.00", "Кофе", 0);

        String csv = "date;amount;description\n2026-06-01;-180.00;Кофе\n2026-06-01;+200.00;Кэшбэк\n";
        importService.importCsv(userId, accountId, "sign.csv", csv);

        ArgumentCaptor<Operation> captor = ArgumentCaptor.forClass(Operation.class);
        Mockito.verify(operationRepository, Mockito.times(2)).save(captor.capture());
        List<Operation> saved = captor.getAllValues();
        assertThat(saved).anySatisfy(op -> {
            assertThat(op.getAmount()).isEqualByComparingTo("-180.00");
            assertThat(op.getType()).isEqualTo("EXPENSE");
        });
        assertThat(saved).anySatisfy(op -> {
            assertThat(op.getAmount()).isEqualByComparingTo("+200.00");
            assertThat(op.getType()).isEqualTo("INCOME");
        });
        // Вариант A: при импорте категория не задаётся — размечается вручную.
        assertThat(saved).allSatisfy(op -> assertThat(op.getCategory()).isNull());
    }

    @Test
    void invalidHeaderRejected() {
        assertThatThrownBy(() -> importService.importCsv(userId, accountId,
                "bad.csv", "wrong;header\n2026-06-01;-180.00;Кофе\n"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("заголовок");
    }

    @Test
    void importTriggersTransferMatchingForCurrentUser() {
        // После вставки операций дня запускается поиск пар переводов по текущему пользователю
        // (SPEC 4.6.2 п.7): половина перевода из этого файла может быть сопоставлена
        // с ранее импортированной половиной из другого файла.
        givenExisting("2026-06-01", "-5000.00", "Перевод на карту", 0);

        String csv = "date;amount;description\n2026-06-01;-5000.00;Перевод на карту\n";
        importService.importCsv(userId, accountId, "wallet.csv", csv);

        Mockito.verify(transferMatcher).matchTransfers(userId);
    }

    @Test
    void invalidHeaderDoesNotTriggerTransferMatching() {
        assertThatThrownBy(() -> importService.importCsv(userId, accountId,
                "bad.csv", "wrong;header\n2026-06-01;-180.00;Кофе\n"))
                .isInstanceOf(IllegalArgumentException.class);

        Mockito.verify(transferMatcher, Mockito.never()).matchTransfers(Mockito.anyLong());
    }

    // ---------- Сериализация импорта дня (SPEC 4.6.5, конкурентность) ----------

    @Test
    void locksDayBeforeReadingExistingOperations() {
        // Два дня в файле — на каждый должен быть взят advisory-lock ДО чтения операций дня.
        givenExisting("2026-06-01", "-180.00", "Кофе", 0);
        givenExisting("2026-06-02", "-50.00", "Чай", 0);

        String csv = "date;amount;description\n"
                + "2026-06-01;-180.00;Кофе\n"
                + "2026-06-02;-50.00;Чай\n";
        importService.importCsv(userId, accountId, "days.csv", csv);

        Mockito.verify(dayLock).lock(accountId, LocalDate.of(2026, 6, 1));
        Mockito.verify(dayLock).lock(accountId, LocalDate.of(2026, 6, 2));

        // Блокировка дня берётся раньше чтения существующих операций — иначе дельта
        // дня не была бы защищена от параллельного импорта.
        org.mockito.InOrder inOrder = Mockito.inOrder(dayLock, operationRepository);
        inOrder.verify(dayLock).lock(accountId, LocalDate.of(2026, 6, 1));
        inOrder.verify(operationRepository)
                .findByAccountAndDate(userId, accountId, LocalDate.of(2026, 6, 1));
    }

    // ---------- selectOperationsToAdd (выбор операций к добавлению) ----------

    @Test
    void selectFromEmptyFileReturnsNothing() {
        List<CsvParser.CsvRow> toAdd = importService.selectOperationsToAdd(
                List.of(), List.of(operation("-180.00", "Кофе")));

        assertThat(toAdd).isEmpty();
    }

    @Test
    void selectIntoEmptyDatabaseReturnsAllFileRows() {
        List<CsvParser.CsvRow> rows = List.of(
                csvRow("2026-06-01", "-180.00", "Кофе"),
                csvRow("2026-06-01", "+200.00", "Кэшбэк"));

        List<CsvParser.CsvRow> toAdd = importService.selectOperationsToAdd(rows, List.of());

        assertThat(toAdd).containsExactlyElementsOf(rows);
    }

    @Test
    void selectSkipsRowsAlreadyPresentInDatabase() {
        List<CsvParser.CsvRow> rows = List.of(
                csvRow("2026-06-01", "-180.00", "Кофе"),
                csvRow("2026-06-01", "+200.00", "Кэшбэк"));

        List<CsvParser.CsvRow> toAdd = importService.selectOperationsToAdd(rows,
                List.of(operation("-180.00", "Кофе"), operation("+200.00", "Кэшбэк")));

        assertThat(toAdd).isEmpty();
    }

    @Test
    void selectReturnsOnlyMissingDuplicates() {
        // В файле 3 кофе, в БД — 2. Добавить нужно ровно одну копию.
        List<CsvParser.CsvRow> rows = List.of(
                csvRow("2026-06-01", "-180.00", "Кофе"),
                csvRow("2026-06-01", "-180.00", "Кофе"),
                csvRow("2026-06-01", "-180.00", "Кофе"));

        List<CsvParser.CsvRow> toAdd = importService.selectOperationsToAdd(rows,
                List.of(operation("-180.00", "Кофе"), operation("-180.00", "Кофе")));

        assertThat(toAdd).hasSize(1);
        assertThat(toAdd.getFirst().description()).isEqualTo("Кофе");
        assertThat(toAdd.getFirst().amount()).isEqualByComparingTo("-180.00");
    }

    @Test
    void selectReturnsNothingWhenDatabaseHasMoreCopiesThanFile() {
        // В файле 1 кофе, в БД — 3. Ничего добавлять нельзя, ничего не удаляем.
        List<CsvParser.CsvRow> rows = List.of(csvRow("2026-06-01", "-180.00", "Кофе"));

        List<CsvParser.CsvRow> toAdd = importService.selectOperationsToAdd(rows,
                List.of(operation("-180.00", "Кофе"),
                        operation("-180.00", "Кофе"),
                        operation("-180.00", "Кофе")));

        assertThat(toAdd).isEmpty();
    }

    @Test
    void selectDistinguishesOperationsByDescription() {
        List<CsvParser.CsvRow> rows = List.of(csvRow("2026-06-01", "-100.00", "Кофе"));

        List<CsvParser.CsvRow> toAdd = importService.selectOperationsToAdd(rows,
                List.of(operation("-100.00", "Чай")));

        assertThat(toAdd).hasSize(1);
        assertThat(toAdd.getFirst().description()).isEqualTo("Кофе");
    }

    @Test
    void selectNormalizesAmountScale() {
        // Сумма в файле -180.0, в БД -180.00: это одна и та же операция.
        List<CsvParser.CsvRow> rows = List.of(csvRow("2026-06-01", "-180.0", "Кофе"));

        List<CsvParser.CsvRow> toAdd = importService.selectOperationsToAdd(rows,
                List.of(operation("-180.00", "Кофе")));

        assertThat(toAdd).isEmpty();
    }

    @Test
    void selectResultIsIndependentOfOrder() {
        List<CsvParser.CsvRow> rows = List.of(
                csvRow("2026-06-01", "-50.00", "Чай"),
                csvRow("2026-06-01", "-180.00", "Кофе"));

        List<CsvParser.CsvRow> toAdd = importService.selectOperationsToAdd(rows,
                List.of(operation("-180.00", "Кофе")));

        assertThat(toAdd).hasSize(1);
        assertThat(toAdd.getFirst().description()).isEqualTo("Чай");
    }

    // ---------- Вспомогательные методы ----------

    private static CsvParser.CsvRow csvRow(String date, String amount, String description) {
        return new CsvParser.CsvRow(LocalDate.parse(date), new BigDecimal(amount), description);
    }

    private static Operation operation(String amount, String description) {
        Operation op = new Operation();
        op.setAmount(new BigDecimal(amount));
        op.setDescription(description);
        return op;
    }

    /**
     * Настраивает findByAccountAndDate: за день накапливаются операции с указанными суммой/описанием.
     */
    private void givenExisting(String date, String amount, String description, int count) {
        LocalDate day = LocalDate.parse(date);
        for (int i = 0; i < count; i++) {
            Operation op = new Operation();
            op.setAmount(new BigDecimal(amount));
            op.setDescription(description);
            existingByDate.computeIfAbsent(day, k -> new ArrayList<>()).add(op);
        }
    }
}
