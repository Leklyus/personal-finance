package org.example.personalfinance.importcsv.service;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.example.personalfinance.importcsv.entity.ImportBatch;
import org.example.personalfinance.importcsv.parser.CsvParser;
import org.example.personalfinance.importcsv.repository.ImportBatchRepository;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.transfer.service.TransferMatcher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class ImportService {

    private final ImportBatchRepository importBatchRepository;
    private final OperationRepository operationRepository;
    private final TransferMatcher transferMatcher;

    public ImportService(ImportBatchRepository importBatchRepository,
                         OperationRepository operationRepository,
                         TransferMatcher transferMatcher) {
        this.importBatchRepository = importBatchRepository;
        this.operationRepository = operationRepository;
        this.transferMatcher = transferMatcher;
    }

    public record ImportResult(int added, int replacedDays, int errors) {}

    /**
     * Импортирует CSV-файл. Полная замена дня.
     */
    @Transactional(rollbackFor = Exception.class)
    public ImportResult importCsv(Long userId, Long accountId, String filename, String csvContent) {
        if (!csvContent.lines().findFirst().map(CsvParser::isValidHeader).orElse(false)) {
            throw new IllegalArgumentException("Invalid CSV header. Expected: date;amount;description");
        }

        Map<LocalDate, List<CsvParser.CsvRow>> grouped = CsvParser.parse(csvContent);

        ImportBatch batch = new ImportBatch();
        batch.setUserId(userId);
        batch.setAccountId(accountId);
        batch.setFilename(filename);

        int added = 0;
        int replacedDays = 0;
        int errors = 0;

        for (Map.Entry<LocalDate, List<CsvParser.CsvRow>> entry : grouped.entrySet()) {
            LocalDate date = entry.getKey();
            List<CsvParser.CsvRow> rows = entry.getValue();

            // Check validity — if any row is invalid, skip entire day
            if (!isDayValid(rows)) {
                errors += rows.size();
                continue;
            }

            // Find existing operations for this account + date
            List<Operation> existing = operationRepository.findByAccountAndDate(userId, accountId, date);

            if (!existing.isEmpty()) {
                // Replace day
                operationRepository.deleteAll(existing);
                replacedDays++;
            }

            // Insert new operations
            for (CsvParser.CsvRow row : rows) {
                Operation op = new Operation();
                op.setUserId(userId);
                op.setAccount(null); // TODO: set account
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
        batch.setErrorCount(errors);
        importBatchRepository.save(batch);

        // Match transfers after import
        transferMatcher.matchTransfers(userId);

        return new ImportResult(added, replacedDays, errors);
    }

    private boolean isDayValid(List<CsvParser.CsvRow> rows) {
        for (CsvParser.CsvRow row : rows) {
            if (row.amount() == null || row.description() == null || row.description().isBlank()) {
                return false;
            }
        }
        return true;
    }
}
