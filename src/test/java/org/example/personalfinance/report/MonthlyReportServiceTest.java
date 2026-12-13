package org.example.personalfinance.report;

import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.report.service.MonthlyReportService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

class MonthlyReportServiceTest {

    private final OperationRepository operationRepository = Mockito.mock(OperationRepository.class);
    private final MonthlyReportService service = new MonthlyReportService(operationRepository);

    @Test
    void shouldGenerateEmptyReportForMonthWithoutOperations() {
        Mockito.when(operationRepository.sumIncome(eq(1L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(BigDecimal.ZERO);
        Mockito.when(operationRepository.sumExpense(eq(1L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(BigDecimal.ZERO);
        Mockito.when(operationRepository.breakdownByCategory(eq(1L), any(), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.of());

        MonthlyReportService.MonthlyReport report = service.generate(1L, "2026-01");

        assertThat(report.totalIncome()).isEqualByComparingTo("0");
        assertThat(report.totalExpense()).isEqualByComparingTo("0");
        assertThat(report.balance()).isEqualByComparingTo("0");
        assertThat(report.incomeBreakdown()).isEmpty();
        assertThat(report.expenseBreakdown()).isEmpty();
    }

    @Test
    void shouldBuildBreakdownWithPercentAndCount() {
        Mockito.when(operationRepository.sumIncome(eq(1L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(new BigDecimal("100000"));
        Mockito.when(operationRepository.sumExpense(eq(1L), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(new BigDecimal("-3000"));
        Mockito.when(operationRepository.breakdownByCategory(eq(1L), eq("INCOME"), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.<Object[]>of(new Object[]{"Зарплата", new BigDecimal("100000"), 1L}));
        Mockito.when(operationRepository.breakdownByCategory(eq(1L), eq("EXPENSE"), any(LocalDate.class), any(LocalDate.class)))
                .thenReturn(List.<Object[]>of(new Object[]{"Продукты", new BigDecimal("-3000"), 2L}));

        MonthlyReportService.MonthlyReport report = service.generate(1L, "2026-01");

        assertThat(report.totalIncome()).isEqualByComparingTo("100000");
        assertThat(report.totalExpense()).isEqualByComparingTo("3000");
        assertThat(report.balance()).isEqualByComparingTo("97000");
        assertThat(report.incomeBreakdown()).hasSize(1);
        assertThat(report.incomeBreakdown().get(0).categoryName()).isEqualTo("Зарплата");
        assertThat(report.incomeBreakdown().get(0).percent()).isEqualTo(100.0);
        assertThat(report.expenseBreakdown().get(0).total()).isEqualByComparingTo("3000");
        assertThat(report.expenseBreakdown().get(0).count()).isEqualTo(2);
    }
}
