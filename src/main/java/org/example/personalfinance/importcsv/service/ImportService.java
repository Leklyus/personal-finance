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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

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

    public record ImportResult(int added, int replacedDays, int errors) {}

    /**
     * Импортирует CSV-файл. Полная замена дня.
     * Всем операциям дня проставляется указанная категория.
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
        int replacedDays = 0;

        for (Map.Entry<LocalDate, List<CsvParser.CsvRow>> entry : grouped.entrySet()) {
            LocalDate date = entry.getKey();
            List<CsvParser.CsvRow> rows = entry.getValue();

            List<Operation> existing = operationRepository.findByAccountAndDate(userId, accountId, date);
            if (!existing.isEmpty()) {
                // Замена дня не должна «осиротить» вторую половину перевода:
                // распускаем затронутые пары целиком до удаления операций дня.
                Set<UUID> affectedGroups = existing.stream()
                        .map(Operation::getTransferGroupId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
                transferMatcher.dissolveTransfers(userId, affectedGroups);

                operationRepository.deleteAll(existing);
                replacedDays++;
            }

            for (CsvParser.CsvRow row : rows) {
                Operation op = new Operation();
                op.setUserId(userId);
                op.setAccount(account);
                op.setCategory(category);
                op.setOperationDate(date);
                op.setAmount(row.amount());
                op.setDescription(row.description());
                op.setType(row.amount().compareTo(BigDecimal.ZERO) > 0 ? "INCOME" : "EXPENSE");
                op.setImportBatch(batch);
                operationRepository.save(op);
                added++;
            }
        }

        batch.setAddedCount(added);
        batch.setReplacedDaysCount(replacedDays);
        batch.setErrorCount(parsed.errorRows());
        importBatchRepository.save(batch);

        transferMatcher.matchTransfers(userId);

        return new ImportResult(added, replacedDays, parsed.errorRows());
    }
}
