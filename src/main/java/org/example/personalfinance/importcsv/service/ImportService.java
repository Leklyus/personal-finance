package org.example.personalfinance.importcsv.service;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.repository.AccountRepository;
import org.example.personalfinance.importcsv.entity.ImportBatch;
import org.example.personalfinance.importcsv.parser.CsvParser;
import org.example.personalfinance.importcsv.repository.ImportBatchRepository;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.transfer.service.TransferMatcher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ImportService {

    private final ImportBatchRepository importBatchRepository;
    private final OperationRepository operationRepository;
    private final AccountRepository accountRepository;
    private final TransferMatcher transferMatcher;
    private final DayLock dayLock;

    public ImportService(ImportBatchRepository importBatchRepository,
                         OperationRepository operationRepository,
                         AccountRepository accountRepository,
                         TransferMatcher transferMatcher,
                         DayLock dayLock) {
        this.importBatchRepository = importBatchRepository;
        this.operationRepository = operationRepository;
        this.accountRepository = accountRepository;
        this.transferMatcher = transferMatcher;
        this.dayLock = dayLock;
    }

    public record ImportResult(int added, int touchedDays, int errors) {}

    /** Ключ идентичности операции в рамках дня: сумма + описание. */
    private record OperationKey(BigDecimal amount, String description) {
        // BigDecimal в ключе должен сравниваться по значению, а не по scale,
        // иначе «-180.00» из БД и «-180.0» из файла считались бы разными.
        OperationKey {
            amount = amount.stripTrailingZeros();
        }
    }

    /**
     * Импортирует CSV-файл в режиме слияния (union) дня.
     *
     * <p>Операции из файла только <b>дополняют</b> уже существующие операции дня по счёту;
     * существующие операции <b>не удаляются</b>. Для каждого дня строится мультимножество
     * операций (ключ — сумма + описание, значение — количество вхождений), и добавляются
     * только недостающие копии: {@code delta = max(0, count_файл − count_БД)}. Благодаря
     * этому повторный импорт не создаёт дублей, а импорт более старой (неполной) выписки
     * после новой не теряет данные, и результат не зависит от порядка импорта.
     *
     * <p>Категория при импорте <b>не задаётся</b>: все созданные операции получают
     * {@code category_id = NULL} и размечаются пользователем вручную после импорта.
     * Это позволяет разнородным операциям одного файла (например, зарплата и кофе)
     * иметь разные категории.
     *
     * <p>Параллельные импорты по одному {@code (счёт, день)} сериализуются
     * advisory-lock'ом PostgreSQL (см. {@link DayLock} и SPEC 4.6.5): дельта дня
     * вычисляется под блокировкой, поэтому два импорта не могут задвоить операции.
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportResult importCsv(Long userId, Long accountId,
                                  String filename, String csvContent) {
        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Счёт не найден"));

        if (csvContent == null || csvContent.isBlank()) {
            throw new IllegalArgumentException("Файл пустой");
        }
        String firstLine = csvContent.lines().findFirst().orElse("");
        if (!CsvParser.isValidHeader(firstLine)) {
            throw new IllegalArgumentException("Неверный заголовок. Ожидается: date;amount;description");
        }

        CsvParser.ParseResult parsed = CsvParser.parse(csvContent);
        Map<LocalDate, List<CsvParser.CsvRow>> grouped = parsed.validDays();

        ImportBatch batch = new ImportBatch();
        batch.setUserId(userId);
        batch.setAccountId(accountId);
        batch.setFilename(filename != null ? filename : "unknown.csv");
        batch = importBatchRepository.save(batch);

        int added = 0;
        int touchedDays = 0;

        for (Map.Entry<LocalDate, List<CsvParser.CsvRow>> entry : grouped.entrySet()) {
            LocalDate date = entry.getKey();
            List<CsvParser.CsvRow> rows = entry.getValue();

            // Сериализуем параллельные импорты того же (счёт, день): дельта ниже
            // вычисляется под блокировкой, поэтому второй импорт увидит операции первого.
            dayLock.lock(accountId, date);

            List<Operation> existing = operationRepository.findByAccountAndDate(userId, accountId, date);
            List<CsvParser.CsvRow> toAdd = selectOperationsToAdd(rows, existing);

            // Добавляем только недостающие копии. Ничего не удаляем.
            for (CsvParser.CsvRow row : toAdd) {
                Operation op = new Operation();
                op.setUserId(userId);
                op.setAccount(account);
                op.setCategory(null);
                op.setOperationDate(date);
                op.setAmount(row.amount());
                op.setDescription(row.description());
                op.setType(row.amount().compareTo(BigDecimal.ZERO) > 0 ? "INCOME" : "EXPENSE");
                op.setImportBatch(batch);
                operationRepository.save(op);
                added++;
            }
            if (!toAdd.isEmpty()) {
                touchedDays++;
            }
        }

        batch.setAddedCount(added);
        batch.setTouchedDaysCount(touchedDays);
        batch.setErrorCount(parsed.errorRows());
        importBatchRepository.save(batch);

        transferMatcher.matchTransfers(userId);

        return new ImportResult(added, touchedDays, parsed.errorRows());
    }

    /**
     * Выбирает из операций дня, прочитанных из файла, только те, которых не хватает
     * относительно уже существующих операций дня в БД.
     *
     * <p>Обе стороны рассматриваются как мультимножества (ключ — сумма + описание).
     * Для каждого ключа добавляется {@code delta = max(0, count_файл − count_БД)}
     * копий. Существующие операции при этом не удаляются и не изменяются.
     *
     * @param fileRows операции дня из файла
     * @param existing операции дня, уже сохранённые в БД по этому счёту
     * @return операции из файла, которые нужно добавить (ничего не удаляется)
     */
    public List<CsvParser.CsvRow> selectOperationsToAdd(List<CsvParser.CsvRow> fileRows,
                                                        List<Operation> existing) {
        // Мультимножество уже существующих операций дня в БД.
        Map<OperationKey, Integer> dbCounts = new HashMap<>();
        for (Operation op : existing) {
            dbCounts.merge(new OperationKey(op.getAmount(), op.getDescription()), 1, Integer::sum);
        }

        // Оставляем только недостающие копии.
        List<CsvParser.CsvRow> toAdd = new ArrayList<>();
        for (CsvParser.CsvRow row : fileRows) {
            OperationKey key = new OperationKey(row.amount(), row.description());
            int dbCount = dbCounts.getOrDefault(key, 0);
            if (dbCount > 0) {
                // Эта копия уже есть в БД — «погашаем» её и пропускаем.
                dbCounts.put(key, dbCount - 1);
            } else {
                toAdd.add(row);
            }
        }
        return toAdd;
    }
}
