package org.example.personalfinance.report.controller;

import org.example.personalfinance.report.service.MonthlyReportService;
import org.example.personalfinance.report.service.MonthlyReportService.MonthlyReport;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
@RequestMapping("/reports")
public class ReportController {

    private final MonthlyReportService monthlyReportService;

    public ReportController(MonthlyReportService monthlyReportService) {
        this.monthlyReportService = monthlyReportService;
    }

    @GetMapping("/monthly")
    public String monthlyReport(@RequestParam String month,
                                Authentication auth,
                                Model model) {
        Long userId = getCurrentUserId(auth);
        MonthlyReport report = monthlyReportService.generate(userId, month);
        model.addAttribute("report", report);
        return "report/monthly";
    }

    private Long getCurrentUserId(Authentication auth) {
        // TODO: resolve userId from SecurityContext
        return 1L;
    }
}
