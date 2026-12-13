package org.example.personalfinance.report.controller;

import org.example.personalfinance.report.service.MonthlyReportService;
import org.example.personalfinance.report.service.MonthlyReportService.MonthlyReport;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import java.time.YearMonth;

@Controller
@RequestMapping("/reports")
public class ReportController {

    private final MonthlyReportService monthlyReportService;
    private final CurrentUserService currentUserService;

    public ReportController(MonthlyReportService monthlyReportService,
                            CurrentUserService currentUserService) {
        this.monthlyReportService = monthlyReportService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/monthly")
    public String monthlyReport(@RequestParam(required = false) String month,
                                Authentication auth,
                                Model model) {
        Long userId = currentUserService.requireUserId(auth);
        String selectedMonth = (month == null || month.isBlank())
                ? YearMonth.now().toString()
                : month;
        MonthlyReport report = monthlyReportService.generate(userId, selectedMonth);
        model.addAttribute("report", report);
        model.addAttribute("month", selectedMonth);
        return "report/monthly";
    }
}
