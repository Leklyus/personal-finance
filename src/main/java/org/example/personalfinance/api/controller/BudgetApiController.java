package org.example.personalfinance.api.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.personalfinance.api.dto.ApiDtos.BudgetDto;
import org.example.personalfinance.budget.service.BudgetService;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.util.List;

/**
 * REST API бюджетов текущего пользователя (только чтение).
 */
@Tag(name = "Бюджеты", description = "Бюджеты текущего пользователя по категориям за месяц")
@RestController
@RequestMapping("/api/budgets")
public class BudgetApiController {

    private final BudgetService budgetService;
    private final CurrentUserService currentUserService;

    public BudgetApiController(BudgetService budgetService,
                               CurrentUserService currentUserService) {
        this.budgetService = budgetService;
        this.currentUserService = currentUserService;
    }

    @Operation(summary = "Бюджеты за месяц",
            description = "Лимиты, факт расходов, остаток и процент исполнения за месяц (YYYY-MM).")
    @GetMapping
    public List<BudgetDto> budgets(@RequestParam(required = false) String month,
                                   Authentication auth) {
        Long userId = currentUserService.requireUserId(auth);
        String selectedMonth = (month == null || month.isBlank()) ? YearMonth.now().toString() : month;
        return budgetService.findViews(userId, selectedMonth).stream()
                .map(v -> new BudgetDto(v.id(), v.categoryName(), v.limitAmount(),
                        v.spent(), v.remaining(), v.percent()))
                .toList();
    }
}
