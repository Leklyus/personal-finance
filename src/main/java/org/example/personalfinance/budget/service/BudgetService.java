package org.example.personalfinance.budget.service;

import org.example.personalfinance.budget.entity.Budget;
import org.example.personalfinance.budget.repository.BudgetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Service
public class BudgetService {

    private final BudgetRepository budgetRepository;

    public BudgetService(BudgetRepository budgetRepository) {
        this.budgetRepository = budgetRepository;
    }

    @Transactional
    public Budget create(Long userId, String yearMonth, Long categoryId, BigDecimal limitAmount) {
        Budget budget = new Budget();
        budget.setUserId(userId);
        budget.setYearMonth(yearMonth);
        budget.setCategoryId(categoryId);
        budget.setLimitAmount(limitAmount);
        return budgetRepository.save(budget);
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
        Budget budget = budgetRepository.findById(id)
                .filter(b -> b.getUserId().equals(userId))
                .orElseThrow(() -> new IllegalArgumentException("Budget not found"));
        budget.setLimitAmount(limitAmount);
        return budgetRepository.save(budget);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        Budget budget = budgetRepository.findById(id)
                .filter(b -> b.getUserId().equals(userId))
                .orElseThrow(() -> new IllegalArgumentException("Budget not found"));
        budgetRepository.delete(budget);
    }
}
