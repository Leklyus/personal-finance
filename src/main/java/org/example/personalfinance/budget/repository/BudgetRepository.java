package org.example.personalfinance.budget.repository;

import org.example.personalfinance.budget.entity.Budget;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface BudgetRepository extends JpaRepository<Budget, Long> {

    Optional<Budget> findByUserIdAndYearMonthAndCategoryId(Long userId, String yearMonth, Long categoryId);

    List<Budget> findByUserIdAndYearMonthOrderByCategoryId(Long userId, String yearMonth);
}
