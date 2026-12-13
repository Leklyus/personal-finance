package org.example.personalfinance.report.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.personalfinance.report.service.MonthlyReportService;
import org.example.personalfinance.report.service.MonthlyReportService.MonthlyReport;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST-эндпоинт месячного отчёта (спецификация, п. 4.9).
 */
@Tag(name = "Отчёты", description = "Формирование отчётов по операциям")
@RestController
@RequestMapping("/api/reports")
public class ReportApiController {

    private final MonthlyReportService monthlyReportService;
    private final CurrentUserService currentUserService;

    public ReportApiController(MonthlyReportService monthlyReportService,
                               CurrentUserService currentUserService) {
        this.monthlyReportService = monthlyReportService;
        this.currentUserService = currentUserService;
    }

    @Operation(summary = "Месячный отчёт",
            description = "Доходы, расходы, сальдо и разбивка по категориям за месяц (YYYY-MM). "
                    + "Переводы не учитываются. Данные только текущего пользователя.")
    @GetMapping("/monthly")
    public MonthlyReport monthly(@RequestParam String month, Authentication auth) {
        Long userId = currentUserService.requireUserId(auth);
        return monthlyReportService.generate(userId, month);
    }
}
