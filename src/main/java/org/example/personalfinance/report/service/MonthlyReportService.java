package org.example.personalfinance.report.service;

import org.example.personalfinance.operation.repository.OperationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

@Service
public class MonthlyReportService {

    private final OperationRepository operationRepository;

    public MonthlyReportService(OperationRepository operationRepository) {
        this.operationRepository = operationRepository;
    }

    public record MonthlyReport(
            String month,
            BigDecimal totalIncome,
            BigDecimal totalExpense,
            BigDecimal balance,
            List<CategoryBreakdown> incomeBreakdown,
            List<CategoryBreakdown> expenseBreakdown
    ) {}

    public record CategoryBreakdown(
            String categoryName,
            BigDecimal total,
            double percent,
            long count
    ) {}

    /**
     * Формирует отчёт за месяц.
     * Переводы (TRANSFER) не учитываются.
     */
    @Transactional(readOnly = true)
    public MonthlyReport generate(Long userId, String yearMonth) {
        YearMonth ym = YearMonth.parse(yearMonth);
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();

        BigDecimal totalIncome = operationRepository.sumIncome(userId, from, to);
        BigDecimal totalExpense = operationRepository.sumExpense(userId, from, to);
        BigDecimal balance = totalIncome.subtract(totalExpense);

        // TODO: implement category breakdown
        List<CategoryBreakdown> incomeBreakdown = List.of();
        List<CategoryBreakdown> expenseBreakdown = List.of();

        return new MonthlyReport(yearMonth, totalIncome, totalExpense, balance,
                incomeBreakdown, expenseBreakdown);
    }
}
