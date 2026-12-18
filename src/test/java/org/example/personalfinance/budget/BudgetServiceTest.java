package org.example.personalfinance.budget;

import org.example.personalfinance.budget.entity.Budget;
import org.example.personalfinance.budget.repository.BudgetRepository;
import org.example.personalfinance.budget.service.BudgetService;
import org.example.personalfinance.category.entity.Category;
import org.example.personalfinance.category.repository.CategoryRepository;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BudgetServiceTest {

    private final Long userId = 1L;
    private final Long categoryId = 5L;

    private BudgetRepository budgetRepository;
    private CategoryRepository categoryRepository;
    private OperationRepository operationRepository;
    private BudgetService budgetService;

    @BeforeEach
    void setUp() {
        budgetRepository = Mockito.mock(BudgetRepository.class);
        categoryRepository = Mockito.mock(CategoryRepository.class);
        operationRepository = Mockito.mock(OperationRepository.class);
        budgetService = new BudgetService(budgetRepository, categoryRepository, operationRepository);
    }

    /**
     * Бюджет можно задать только для существующей категории текущего пользователя.
     *
     * <p>Примечание: требование SPEC 4.8 «только для категорий с {@code direction = EXPENSE}»
     * сейчас нереализуемо — признак {@code direction} удалён из категорий
     * (changeset {@code 008-drop-categories-direction}). Поэтому проверяется реально
     * существующая валидация: категория обязана принадлежать текущему пользователю.
     */
    @Test
    void shouldRejectBudgetForCategoryNotOwnedByUser() {
        Mockito.when(categoryRepository.findByIdAndUserId(categoryId, userId))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> budgetService.create(userId, "2026-06", categoryId, new BigDecimal("10000")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("не найдена");
        Mockito.verify(budgetRepository, Mockito.never()).save(Mockito.any());
    }

    @Test
    void shouldCalculateRemainingBudget() {
        Budget budget = new Budget();
        budget.setId(1L);
        budget.setUserId(userId);
        budget.setYearMonth("2026-06");
        budget.setCategoryId(categoryId);
        budget.setLimitAmount(new BigDecimal("10000.00"));
        Mockito.when(budgetRepository.findByUserIdAndYearMonthOrderByCategoryId(userId, "2026-06"))
                .thenReturn(List.of(budget));

        // Расходы по категории за месяц (в БД хранятся отрицательными).
        Mockito.when(operationRepository.sumExpenseByCategory(
                        Mockito.eq(userId), Mockito.eq(categoryId),
                        Mockito.any(), Mockito.any()))
                .thenReturn(new BigDecimal("-3000.00"));

        Category category = new Category();
        category.setId(categoryId);
        category.setName("Продукты");
        Mockito.when(categoryRepository.findById(categoryId)).thenReturn(Optional.of(category));

        List<BudgetService.BudgetView> views = budgetService.findViews(userId, "2026-06");

        assertThat(views).hasSize(1);
        BudgetService.BudgetView view = views.getFirst();
        assertThat(view.categoryName()).isEqualTo("Продукты");
        assertThat(view.limitAmount()).isEqualByComparingTo("10000.00");
        assertThat(view.spent()).isEqualByComparingTo("3000.00");
        assertThat(view.remaining()).isEqualByComparingTo("7000.00");
        assertThat(view.percent()).isEqualTo(30);
    }
}
