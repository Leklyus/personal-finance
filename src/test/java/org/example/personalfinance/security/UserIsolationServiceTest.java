package org.example.personalfinance.security;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.repository.AccountRepository;
import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.budget.entity.Budget;
import org.example.personalfinance.budget.repository.BudgetRepository;
import org.example.personalfinance.budget.service.BudgetService;
import org.example.personalfinance.category.repository.CategoryRepository;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.operation.service.OperationService;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Изоляция данных по {@code user_id} на уровне сервисов (SPEC 4.1) — без Docker.
 *
 * <p>Проверяет, что сервисные методы фильтруют данные по текущему пользователю:
 * чужие сущности недоступны, а запросы уходят в репозиторий с переданным {@code userId}.
 * Полноценная проверка на реальной БД — в {@code UserIsolationIT} (Testcontainers).
 */
class UserIsolationServiceTest {

    private static final Long USER_A = 1L;
    private static final Long USER_B = 2L;

    // ---------- OperationService ----------

    @Test
    void operationServiceDoesNotReturnOtherUsersOperationById() {
        OperationRepository operationRepository = Mockito.mock(OperationRepository.class);
        OperationService service = new OperationService(operationRepository, Mockito.mock(CategoryRepository.class));

        // Операция принадлежит B, а запрашивает её A.
        Operation ofB = new Operation();
        ofB.setId(100L);
        ofB.setUserId(USER_B);
        Mockito.when(operationRepository.findById(100L)).thenReturn(Optional.of(ofB));

        assertThat(service.findByIdAndUser(100L, USER_A)).isEmpty();
        assertThat(service.findByIdAndUser(100L, USER_B)).isPresent();
    }

    @Test
    void operationServiceRejectsEditingOtherUsersOperation() {
        OperationRepository operationRepository = Mockito.mock(OperationRepository.class);
        OperationService service = new OperationService(operationRepository, Mockito.mock(CategoryRepository.class));

        Operation ofB = new Operation();
        ofB.setId(100L);
        ofB.setUserId(USER_B);
        Mockito.when(operationRepository.findById(100L)).thenReturn(Optional.of(ofB));

        assertThatThrownBy(() -> service.updateCategoryAndDescription(100L, USER_A, null, "hack"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not found");
        Mockito.verify(operationRepository, Mockito.never()).save(Mockito.any());
    }

    @Test
    void operationListQueryIsScopedToCurrentUser() {
        OperationRepository operationRepository = Mockito.mock(OperationRepository.class);
        OperationService service = new OperationService(operationRepository, Mockito.mock(CategoryRepository.class));
        Mockito.when(operationRepository.findByUserIdOrderByOperationDateDesc(USER_A)).thenReturn(List.of());

        service.findByUserIdAndAccount(USER_A, null);

        Mockito.verify(operationRepository).findByUserIdOrderByOperationDateDesc(USER_A);
        Mockito.verify(operationRepository, Mockito.never()).findByUserIdOrderByOperationDateDesc(USER_B);
    }

    // ---------- AccountService ----------

    @Test
    void accountServiceDoesNotReturnOtherUsersAccount() {
        AccountRepository accountRepository = Mockito.mock(AccountRepository.class);
        AccountService service = new AccountService(accountRepository);

        Account ofB = new Account();
        ofB.setId(50L);
        ofB.setUserId(USER_B);
        Mockito.when(accountRepository.findByIdAndUserId(50L, USER_B)).thenReturn(Optional.of(ofB));
        Mockito.when(accountRepository.findByIdAndUserId(50L, USER_A)).thenReturn(Optional.empty());

        assertThat(service.findByIdAndUser(50L, USER_A)).isEmpty();
        assertThat(service.findByIdAndUser(50L, USER_B)).isPresent();
    }

    // ---------- BudgetService ----------

    @Test
    void budgetServiceDoesNotReturnOtherUsersBudget() {
        BudgetRepository budgetRepository = Mockito.mock(BudgetRepository.class);
        BudgetService service = new BudgetService(budgetRepository,
                Mockito.mock(CategoryRepository.class), Mockito.mock(OperationRepository.class));

        Budget ofB = new Budget();
        ofB.setId(70L);
        ofB.setUserId(USER_B);
        ofB.setLimitAmount(new BigDecimal("1000.00"));
        Mockito.when(budgetRepository.findById(70L)).thenReturn(Optional.of(ofB));

        assertThat(service.findByIdAndUser(70L, USER_A)).isEmpty();
        assertThat(service.findByIdAndUser(70L, USER_B)).isPresent();
    }

    @Test
    void budgetServiceRejectsDeletingOtherUsersBudget() {
        BudgetRepository budgetRepository = Mockito.mock(BudgetRepository.class);
        BudgetService service = new BudgetService(budgetRepository,
                Mockito.mock(CategoryRepository.class), Mockito.mock(OperationRepository.class));

        Budget ofB = new Budget();
        ofB.setId(70L);
        ofB.setUserId(USER_B);
        Mockito.when(budgetRepository.findById(70L)).thenReturn(Optional.of(ofB));

        assertThatThrownBy(() -> service.delete(70L, USER_A))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("не найден");
        Mockito.verify(budgetRepository, Mockito.never()).delete(Mockito.any());
    }
}
