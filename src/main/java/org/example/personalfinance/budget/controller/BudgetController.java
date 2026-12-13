package org.example.personalfinance.budget.controller;

import org.example.personalfinance.budget.service.BudgetService;
import org.example.personalfinance.category.service.CategoryService;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.math.BigDecimal;
import java.time.YearMonth;

@Controller
@RequestMapping("/budgets")
public class BudgetController {

    private final BudgetService budgetService;
    private final CategoryService categoryService;
    private final CurrentUserService currentUserService;

    public BudgetController(BudgetService budgetService,
                            CategoryService categoryService,
                            CurrentUserService currentUserService) {
        this.budgetService = budgetService;
        this.categoryService = categoryService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String list(@RequestParam(required = false) String month,
                       Authentication auth,
                       Model model) {
        Long userId = currentUserService.requireUserId(auth);
        String selectedMonth = (month == null || month.isBlank())
                ? YearMonth.now().toString()
                : month;
        model.addAttribute("month", selectedMonth);
        model.addAttribute("budgets", budgetService.findViews(userId, selectedMonth));
        model.addAttribute("categories", categoryService.findByUserId(userId));
        return "budgets/list";
    }

    @PostMapping
    public String create(@RequestParam String yearMonth,
                         @RequestParam Long categoryId,
                         @RequestParam BigDecimal limitAmount,
                         Authentication auth,
                         RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            budgetService.create(userId, yearMonth, categoryId, limitAmount);
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/budgets?month=" + yearMonth;
    }

    @PostMapping("/{id}/update")
    public String update(@PathVariable Long id,
                         @RequestParam BigDecimal limitAmount,
                         @RequestParam String month,
                         Authentication auth,
                         RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            budgetService.update(id, userId, limitAmount);
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/budgets?month=" + month;
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id,
                         @RequestParam String month,
                         Authentication auth,
                         RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            budgetService.delete(id, userId);
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/budgets?month=" + month;
    }
}
