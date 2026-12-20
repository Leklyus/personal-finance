package org.example.personalfinance.security;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.repository.AccountOwnerRepository;
import org.example.personalfinance.account.repository.AccountRepository;
import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.budget.entity.Budget;
import org.example.personalfinance.budget.repository.BudgetRepository;
import org.example.personalfinance.budget.service.BudgetService;
import org.example.personalfinance.category.repository.CategoryRepository;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.operation.service.OperationService;
import org.example.personalfinance.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Изоляция данных по владению счётом (SPEC 4.1) на уровне сервисов — без Docker.
 *
 * <p>Проверяет, что сервисные методы проверяют владение счётом через
 * {@code account_owners}: чужие сущности недоступны, а запросы уходят в репозиторий
 * с переданным {@code userId}. Полноценная проверка на реальной БД — в
 * {@code UserIsolationIT} (Testcontainers).
 */
class UserIsolationServiceTest {

    private static final Long USER_A = 1L;
    private static final Long USER_B = 2L;

    private static Account accountOf(Long accountId) {
        Account account = new Account();
        account.setId(accountId);
        return account;
    }

    // ---------- OperationService ----------

    @Test
    void operationServiceDoesNotReturnOperationOnAccountNotOwnedByUser() {
        OperationRepository operationRepository = Mockito.mock(OperationRepository.class);
        AccountOwnerRepository owners = Mockito.mock(AccountOwnerRepository.class);
        OperationService service = new OperationService(operationRepository,
                Mockito.mock(CategoryRepository.class), owners);

        // Операция на счёте 50; пользователь A не владеет им, пользователь B — владеет.
        Operation op = new Operation();
        op.setId(100L);
        op.setAccount(accountOf(50L));
        Mockito.when(operationRepository.findById(100L)).thenReturn(Optional.of(op));
        Mockito.when(owners.existsByAccountIdAndUserId(50L, USER_A)).thenReturn(false);
        Mockito.when(owners.existsByAccountIdAndUserId(50L, USER_B)).thenReturn(true);

        assertThat(service.findByIdAndUser(100L, USER_A)).isEmpty();
        assertThat(service.findByIdAndUser(100L, USER_B)).isPresent();
    }

    @Test
    void operationServiceRejectsEditingOperationOnAccountNotOwnedByUser() {
        OperationRepository operationRepository = Mockito.mock(OperationRepository.class);
        AccountOwnerRepository owners = Mockito.mock(AccountOwnerRepository.class);
        OperationService service = new OperationService(operationRepository,
                Mockito.mock(CategoryRepository.class), owners);

        Operation op = new Operation();
        op.setId(100L);
        op.setAccount(accountOf(50L));
        Mockito.when(operationRepository.findById(100L)).thenReturn(Optional.of(op));
        Mockito.when(owners.existsByAccountIdAndUserId(50L, USER_A)).thenReturn(false);

        assertThatThrownBy(() -> service.updateCategoryAndDescription(100L, USER_A, null, "hack"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not found");
        Mockito.verify(operationRepository, Mockito.never()).save(Mockito.any());
    }

    @Test
    void operationListQueryIsScopedToCurrentUser() {
        OperationRepository operationRepository = Mockito.mock(OperationRepository.class);
        OperationService service = new OperationService(operationRepository,
                Mockito.mock(CategoryRepository.class), Mockito.mock(AccountOwnerRepository.class));
        Mockito.when(operationRepository.findByUserIdOrderByOperationDateDesc(USER_A)).thenReturn(List.of());

        service.findByUserIdAndAccount(USER_A, null);

        Mockito.verify(operationRepository).findByUserIdOrderByOperationDateDesc(USER_A);
        Mockito.verify(operationRepository, Mockito.never()).findByUserIdOrderByOperationDateDesc(USER_B);
    }

    // ---------- AccountService ----------

    @Test
    void accountServiceDoesNotReturnAccountNotOwnedByUser() {
        AccountRepository accountRepository = Mockito.mock(AccountRepository.class);
        AccountOwnerRepository owners = Mockito.mock(AccountOwnerRepository.class);
        AccountService service = new AccountService(accountRepository, owners,
                Mockito.mock(UserRepository.class));

        Account account = accountOf(50L);
        Mockito.when(accountRepository.findByIdAndOwner(50L, USER_B)).thenReturn(Optional.of(account));
        Mockito.when(accountRepository.findByIdAndOwner(50L, USER_A)).thenReturn(Optional.empty());

        assertThat(service.findByIdAndUser(50L, USER_A)).isEmpty();
        assertThat(service.findByIdAndUser(50L, USER_B)).isPresent();
    }

    @Test
    void accountServiceRejectsSharingByNonOwner() {
        AccountRepository accountRepository = Mockito.mock(AccountRepository.class);
        AccountOwnerRepository owners = Mockito.mock(AccountOwnerRepository.class);
        UserRepository users = Mockito.mock(UserRepository.class);
        AccountService service = new AccountService(accountRepository, owners, users);

        Mockito.when(owners.existsByAccountIdAndUserId(50L, USER_A)).thenReturn(false);

        assertThatThrownBy(() -> service.share(50L, USER_A, "b@example.com"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("не найден");
        Mockito.verify(owners, Mockito.never()).save(Mockito.any());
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
