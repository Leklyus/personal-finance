package org.example.personalfinance.budget.service;

import org.example.personalfinance.budget.entity.Budget;
import org.example.personalfinance.budget.repository.BudgetRepository;
import org.example.personalfinance.category.entity.Category;
import org.example.personalfinance.category.repository.CategoryRepository;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class BudgetService {

    private final BudgetRepository budgetRepository;
    private final CategoryRepository categoryRepository;
    private final OperationRepository operationRepository;

    public BudgetService(BudgetRepository budgetRepository,
                         CategoryRepository categoryRepository,
                         OperationRepository operationRepository) {
        this.budgetRepository = budgetRepository;
        this.categoryRepository = categoryRepository;
        this.operationRepository = operationRepository;
    }

    /**
     * Строка бюджета для отображения: лимит, факт, остаток, процент исполнения.
     */
    public record BudgetView(Long id, String categoryName, BigDecimal limitAmount,
                             BigDecimal spent, BigDecimal remaining, int percent) {}

    @Transactional
    public Budget create(Long userId, String yearMonth, Long categoryId, BigDecimal limitAmount) {
        if (yearMonth == null || !yearMonth.matches("\\d{4}-\\d{2}")) {
            throw new IllegalArgumentException("Неверный месяц. Ожидается формат ГГГГ-ММ");
        }
        try {
            YearMonth.parse(yearMonth);
        } catch (Exception e) {
            throw new IllegalArgumentException("Неверный месяц: " + yearMonth);
        }
        if (categoryId == null) {
            throw new IllegalArgumentException("Выберите категорию");
        }
        if (limitAmount == null || limitAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Лимит должен быть больше нуля");
        }
        Category category = categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Категория не найдена"));
        if (budgetRepository.findByUserIdAndYearMonthAndCategoryId(userId, yearMonth, categoryId).isPresent()) {
            throw new IllegalArgumentException(
                    "Бюджет на категорию \"" + category.getName() + "\" для " + yearMonth + " уже задан");
        }
        Budget budget = new Budget();
        budget.setUserId(userId);
        budget.setYearMonth(yearMonth);
        budget.setCategoryId(categoryId);
        budget.setLimitAmount(limitAmount);
        return budgetRepository.save(budget);
    }

    @Transactional(readOnly = true)
    public List<BudgetView> findViews(Long userId, String yearMonth) {
        List<Budget> budgets = budgetRepository.findByUserIdAndYearMonthOrderByCategoryId(userId, yearMonth);
        YearMonth ym = YearMonth.parse(yearMonth);
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();

        List<BudgetView> views = new ArrayList<>();
        for (Budget budget : budgets) {
            BigDecimal spent = operationRepository
                    .sumExpenseByCategory(userId, budget.getCategoryId(), from, to).abs();
            BigDecimal remaining = budget.getLimitAmount().subtract(spent);
            int percent = budget.getLimitAmount().compareTo(BigDecimal.ZERO) == 0 ? 0
                    : spent.multiply(BigDecimal.valueOf(100))
                           .divide(budget.getLimitAmount(), 0, RoundingMode.HALF_UP)
                           .intValue();
            String categoryName = categoryRepository.findById(budget.getCategoryId())
                    .map(Category::getName).orElse("—");
            views.add(new BudgetView(budget.getId(), categoryName,
                    budget.getLimitAmount(), spent, remaining, percent));
        }
        return views;
    }

    @Transactional(readOnly = true)
    public List<Budget> findByUserIdAndMonth(Long userId, String yearMonth) {
        return budgetRepository.findByUserIdAndYearMonthOrderByCategoryId(userId, yearMonth);
    }

    @Transactional(readOnly = true)
    public Optional<Budget> findByIdAndUser(Long id, Long userId) {
        return budgetRepository.findById(id)
                .filter(b -> b.getUserId().equals(userId));
    }

    @Transactional
    public Budget update(Long id, Long userId, BigDecimal limitAmount) {
        if (limitAmount == null || limitAmount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Лимит должен быть больше нуля");
        }
        Budget budget = budgetRepository.findById(id)
                .filter(b -> b.getUserId().equals(userId))
                .orElseThrow(() -> new IllegalArgumentException("Бюджет не найден"));
        budget.setLimitAmount(limitAmount);
        return budgetRepository.save(budget);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        Budget budget = budgetRepository.findById(id)
                .filter(b -> b.getUserId().equals(userId))
                .orElseThrow(() -> new IllegalArgumentException("Бюджет не найден"));
        budgetRepository.delete(budget);
    }
}
