package org.example.personalfinance.budget.controller;

import org.example.personalfinance.budget.service.BudgetService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/budgets")
public class BudgetController {

    private final BudgetService budgetService;

    public BudgetController(BudgetService budgetService) {
        this.budgetService = budgetService;
    }

    @GetMapping
    public String list(@RequestParam String month, Authentication auth, Model model) {
        Long userId = getCurrentUserId(auth);
        model.addAttribute("budgets", budgetService.findByUserIdAndMonth(userId, month));
        return "budgets/list";
    }

    @PostMapping
    public String create(@RequestParam String yearMonth,
                         @RequestParam Long categoryId,
                         @RequestParam java.math.BigDecimal limitAmount,
                         Authentication auth) {
        Long userId = getCurrentUserId(auth);
        budgetService.create(userId, yearMonth, categoryId, limitAmount);
        return "redirect:/budgets?month=" + yearMonth;
    }

    @PutMapping("/{id}")
    public String update(@PathVariable Long id,
                         @RequestParam java.math.BigDecimal limitAmount,
                         Authentication auth) {
        Long userId = getCurrentUserId(auth);
        budgetService.update(id, userId, limitAmount);
        return "redirect:/budgets";
    }

    @DeleteMapping("/{id}")
    public String delete(@PathVariable Long id, Authentication auth) {
        Long userId = getCurrentUserId(auth);
        budgetService.delete(id, userId);
        return "redirect:/budgets";
    }

    private Long getCurrentUserId(Authentication auth) {
        // TODO: resolve userId from SecurityContext
        return 1L;
    }
}
