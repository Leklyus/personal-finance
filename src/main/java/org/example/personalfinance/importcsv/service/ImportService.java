package org.example.personalfinance.importcsv.service;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.repository.AccountRepository;
import org.example.personalfinance.category.entity.Category;
import org.example.personalfinance.category.repository.CategoryRepository;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class ImportService {

    private final ImportBatchRepository importBatchRepository;
    private final OperationRepository operationRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final TransferMatcher transferMatcher;

    public ImportService(ImportBatchRepository importBatchRepository,
                         OperationRepository operationRepository,
                         AccountRepository accountRepository,
                         CategoryRepository categoryRepository,
                         TransferMatcher transferMatcher) {
        this.importBatchRepository = importBatchRepository;
        this.operationRepository = operationRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.transferMatcher = transferMatcher;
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
     * <p>Всем новым операциям дня проставляется указанная категория.
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportResult importCsv(Long userId, Long accountId, Long categoryId,
                                  String filename, String csvContent) {
        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Счёт не найден"));

        Category category = categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Категория не найдена"));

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

            // Мультимножество операций дня из файла.
            Map<OperationKey, Integer> fileCounts = new HashMap<>();
            for (CsvParser.CsvRow row : rows) {
                fileCounts.merge(new OperationKey(row.amount(), row.description()), 1, Integer::sum);
            }

            // Мультимножество уже существующих операций дня в БД.
            List<Operation> existing = operationRepository.findByAccountAndDate(userId, accountId, date);
            Map<OperationKey, Integer> dbCounts = new HashMap<>();
            for (Operation op : existing) {
                dbCounts.merge(new OperationKey(op.getAmount(), op.getDescription()), 1, Integer::sum);
            }

            // Добавляем только недостающие копии. Ничего не удаляем.
            boolean dayTouched = false;
            for (Map.Entry<OperationKey, Integer> fileEntry : fileCounts.entrySet()) {
                OperationKey key = fileEntry.getKey();
                int missing = fileEntry.getValue() - dbCounts.getOrDefault(key, 0);
                for (int i = 0; i < missing; i++) {
                    Operation op = new Operation();
                    op.setUserId(userId);
                    op.setAccount(account);
                    op.setCategory(category);
                    op.setOperationDate(date);
                    op.setAmount(key.amount());
                    op.setDescription(key.description());
                    op.setType(key.amount().compareTo(BigDecimal.ZERO) > 0 ? "INCOME" : "EXPENSE");
                    op.setImportBatch(batch);
                    operationRepository.save(op);
                    added++;
                    dayTouched = true;
                }
            }
            if (dayTouched) {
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
}
