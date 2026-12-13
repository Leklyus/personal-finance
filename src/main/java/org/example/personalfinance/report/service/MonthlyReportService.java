package org.example.personalfinance.report.service;

import org.example.personalfinance.operation.repository.OperationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class MonthlyReportService {

    private static final String UNCATEGORIZED = "Без категории";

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
        BigDecimal totalExpense = operationRepository.sumExpense(userId, from, to).abs();
        BigDecimal balance = totalIncome.subtract(totalExpense);

        List<CategoryBreakdown> incomeBreakdown =
                buildBreakdown(operationRepository.breakdownByCategory(userId, "INCOME", from, to), totalIncome);
        List<CategoryBreakdown> expenseBreakdown =
                buildBreakdown(operationRepository.breakdownByCategory(userId, "EXPENSE", from, to), totalExpense);

        return new MonthlyReport(yearMonth, totalIncome, totalExpense, balance,
                incomeBreakdown, expenseBreakdown);
    }

    private List<CategoryBreakdown> buildBreakdown(List<Object[]> rows, BigDecimal total) {
        List<CategoryBreakdown> result = new ArrayList<>();
        for (Object[] row : rows) {
            String name = row[0] != null ? (String) row[0] : UNCATEGORIZED;
            BigDecimal sum = ((BigDecimal) row[1]).abs();
            long count = ((Number) row[2]).longValue();
            double percent = total.compareTo(BigDecimal.ZERO) == 0 ? 0.0
                    : sum.multiply(BigDecimal.valueOf(100))
                         .divide(total, 1, RoundingMode.HALF_UP)
                         .doubleValue();
            result.add(new CategoryBreakdown(name, sum, percent, count));
        }
        result.sort(Comparator.comparing(CategoryBreakdown::total).reversed());
        return result;
    }
}
