package org.example.personalfinance.transfer;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.repository.AccountOwnerRepository;
import org.example.personalfinance.category.entity.Category;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.transfer.entity.TransferGroup;
import org.example.personalfinance.transfer.repository.TransferGroupRepository;
import org.example.personalfinance.transfer.service.TransferMatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Проверяет требования раздела 4.7 «Переводы между доступными счетами»:
 * автоматический поиск пар, пометка type=TRANSFER + transfer_group_id,
 * обнуление категории, разрыв пары (только владельцем всех счетов группы).
 *
 * <p>Существующий {@code TransferMatcherTest} не затрагивается — это отдельный класс.
 */
class TransferMatchingRequirementsTest {

    private OperationRepository operationRepository;
    private TransferGroupRepository transferGroupRepository;
    private AccountOwnerRepository accountOwnerRepository;
    private TransferMatcher matcher;

    private final Long userId = 1L;
    private Account accountA;
    private Account accountB;

    @BeforeEach
    void setUp() {
        operationRepository = Mockito.mock(OperationRepository.class);
        transferGroupRepository = Mockito.mock(TransferGroupRepository.class);
        accountOwnerRepository = Mockito.mock(AccountOwnerRepository.class);
        matcher = new TransferMatcher(operationRepository, transferGroupRepository, accountOwnerRepository);

        accountA = account(10L, "Кошелёк");
        accountB = account(20L, "Карта");

        // По умолчанию текущий пользователь владеет обоими счетами.
        Mockito.when(accountOwnerRepository.existsByAccountIdAndUserId(Mockito.eq(accountA.getId()), Mockito.eq(userId)))
                .thenReturn(true);
        Mockito.when(accountOwnerRepository.existsByAccountIdAndUserId(Mockito.eq(accountB.getId()), Mockito.eq(userId)))
                .thenReturn(true);

        // save(group) имитирует @PrePersist: проставляет UUID и возвращает объект
        Mockito.when(transferGroupRepository.save(Mockito.any(TransferGroup.class)))
                .thenAnswer(inv -> {
                    TransferGroup g = inv.getArgument(0);
                    if (g.getId() == null) {
                        g.setId(UUID.randomUUID());
                    }
                    return g;
                });
    }

    // ---------- 4.7.2: критерии поиска пар ----------

    @Test
    void matchesDebitAndCreditOnSameDateDifferentAccounts() {
        Operation debit = operation(1L, -5000, "Перевод на карту", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation credit = operation(2L, 5000, "Перевод с кошелька", LocalDate.of(2026, 6, 1), accountB, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, credit)));

        matcher.matchTransfers(userId);

        assertThat(debit.getType()).isEqualTo("TRANSFER");
        assertThat(credit.getType()).isEqualTo("TRANSFER");
        assertThat(debit.getTransferGroupId()).isNotNull();
        assertThat(debit.getTransferGroupId()).isEqualTo(credit.getTransferGroupId());
    }

    @Test
    void matchesOperationsWithOneDayDifference() {
        Operation debit = operation(1L, -3000, "Списание", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation credit = operation(2L, 3000, "Зачисление", LocalDate.of(2026, 6, 2), accountB, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, credit)));

        matcher.matchTransfers(userId);

        assertThat(debit.getType()).isEqualTo("TRANSFER");
        assertThat(credit.getType()).isEqualTo("TRANSFER");
    }

    @Test
    void doesNotMatchWhenDatesDifferMoreThanOneDay() {
        Operation debit = operation(1L, -3000, "Списание", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation credit = operation(2L, 3000, "Зачисление", LocalDate.of(2026, 6, 3), accountB, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, credit)));

        matcher.matchTransfers(userId);

        assertThat(debit.getType()).isEqualTo("EXPENSE");
        assertThat(credit.getType()).isEqualTo("INCOME");
        assertThat(debit.getTransferGroupId()).isNull();
        assertThat(credit.getTransferGroupId()).isNull();
    }

    @Test
    void doesNotMatchDifferentAmounts() {
        Operation debit = operation(1L, -3000, "Списание", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation credit = operation(2L, 2500, "Зачисление", LocalDate.of(2026, 6, 1), accountB, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, credit)));

        matcher.matchTransfers(userId);

        assertThat(debit.getType()).isEqualTo("EXPENSE");
        assertThat(credit.getType()).isEqualTo("INCOME");
    }

    @Test
    void doesNotMatchSameAccount() {
        Operation debit = operation(1L, -3000, "Списание", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation credit = operation(2L, 3000, "Зачисление", LocalDate.of(2026, 6, 1), accountA, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, credit)));

        matcher.matchTransfers(userId);

        assertThat(debit.getType()).isEqualTo("EXPENSE");
        assertThat(credit.getType()).isEqualTo("INCOME");
    }

    @Test
    void doesNotMatchTwoExpenses() {
        Operation debit1 = operation(1L, -3000, "Списание 1", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation debit2 = operation(2L, -3000, "Списание 2", LocalDate.of(2026, 6, 1), accountB, "EXPENSE");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit1, debit2)));

        matcher.matchTransfers(userId);

        assertThat(debit1.getType()).isEqualTo("EXPENSE");
        assertThat(debit2.getType()).isEqualTo("EXPENSE");
    }

    // ---------- 4.7.2.3: пометка пары ----------

    @Test
    void marksBothOperationsAsTransferAndClearsCategory() {
        Category category = new Category();
        Operation debit = operation(1L, -5000, "Списание", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        debit.setCategory(category);
        Operation credit = operation(2L, 5000, "Зачисление", LocalDate.of(2026, 6, 1), accountB, "INCOME");
        credit.setCategory(category);
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, credit)));

        matcher.matchTransfers(userId);

        assertThat(debit.getCategory()).isNull();
        assertThat(credit.getCategory()).isNull();
    }

    @Test
    void createsOneTransferGroupPerPair() {
        Operation debit = operation(1L, -5000, "Списание", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation credit = operation(2L, 5000, "Зачисление", LocalDate.of(2026, 6, 1), accountB, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, credit)));

        matcher.matchTransfers(userId);

        ArgumentCaptor<TransferGroup> captor = ArgumentCaptor.forClass(TransferGroup.class);
        Mockito.verify(transferGroupRepository, Mockito.times(1)).save(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(userId);
    }

    // ---------- 4.7.2.2: жадное сопоставление, приоритет одинаковой даты ----------

    @Test
    void prefersSameDatePairOverOneDayDifference() {
        // debit на 2026-06-01; creditSameDate на 2026-06-01; creditNextDay на 2026-06-02
        Operation debit = operation(1L, -4000, "Списание", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation creditSameDate = operation(2L, 4000, "В тот же день", LocalDate.of(2026, 6, 1), accountB, "INCOME");
        Operation creditNextDay = operation(3L, 4000, "На следующий день", LocalDate.of(2026, 6, 2), accountB, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, creditSameDate, creditNextDay)));

        matcher.matchTransfers(userId);

        assertThat(debit.getType()).isEqualTo("TRANSFER");
        assertThat(creditSameDate.getType()).isEqualTo("TRANSFER");
        assertThat(creditNextDay.getType()).isEqualTo("INCOME");
        assertThat(debit.getTransferGroupId()).isEqualTo(creditSameDate.getTransferGroupId());
    }

    @Test
    void matchesTwoIndependentPairs() {
        Operation debit1 = operation(1L, -1000, "Д1", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation credit1 = operation(2L, 1000, "К1", LocalDate.of(2026, 6, 1), accountB, "INCOME");
        Operation debit2 = operation(3L, -2000, "Д2", LocalDate.of(2026, 6, 5), accountA, "EXPENSE");
        Operation credit2 = operation(4L, 2000, "К2", LocalDate.of(2026, 6, 5), accountB, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit1, credit1, debit2, credit2)));

        matcher.matchTransfers(userId);

        assertThat(debit1.getTransferGroupId()).isEqualTo(credit1.getTransferGroupId());
        assertThat(debit2.getTransferGroupId()).isEqualTo(credit2.getTransferGroupId());
        assertThat(debit1.getTransferGroupId()).isNotEqualTo(debit2.getTransferGroupId());
    }

    // ---------- 4.7.1: разрыв пары ----------

    @Test
    void breakTransferRestoresBothOperationsAndClearsGroup() {
        UUID groupId = UUID.randomUUID();
        Operation debit = operation(1L, -5000, "Списание", LocalDate.of(2026, 6, 1), accountA, "TRANSFER");
        debit.setTransferGroupId(groupId);
        Operation credit = operation(2L, 5000, "Зачисление", LocalDate.of(2026, 6, 1), accountB, "TRANSFER");
        credit.setTransferGroupId(groupId);

        Mockito.when(operationRepository.findById(1L)).thenReturn(java.util.Optional.of(debit));
        Mockito.when(operationRepository.findByTransferGroupId(groupId))
                .thenReturn(List.of(debit, credit));

        matcher.breakTransfer(1L, userId);

        assertThat(debit.getType()).isEqualTo("EXPENSE");
        assertThat(credit.getType()).isEqualTo("INCOME");
        assertThat(debit.getTransferGroupId()).isNull();
        assertThat(credit.getTransferGroupId()).isNull();
    }

    @Test
    void breakTransferIgnoresNonTransferOperation() {
        Operation expense = operation(1L, -5000, "Обычный расход", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Mockito.when(operationRepository.findById(1L)).thenReturn(java.util.Optional.of(expense));

        matcher.breakTransfer(1L, userId);

        assertThat(expense.getType()).isEqualTo("EXPENSE");
        Mockito.verify(operationRepository, Mockito.never())
                .findByTransferGroupId(Mockito.any());
    }

    @Test
    void breakTransferRejectsOperationOnAccountNotOwnedByUser() {
        // Операция на счёте, которым пользователь 2 не владеет.
        Operation debit = operation(1L, -5000, "Чужой перевод", LocalDate.of(2026, 6, 1), accountA, "TRANSFER");
        debit.setTransferGroupId(UUID.randomUUID());
        Mockito.when(operationRepository.findById(1L)).thenReturn(java.util.Optional.of(debit));
        Mockito.when(accountOwnerRepository.existsByAccountIdAndUserId(accountA.getId(), 2L))
                .thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> matcher.breakTransfer(1L, 2L))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(debit.getType()).isEqualTo("TRANSFER");
        Mockito.verify(operationRepository, Mockito.never())
                .findByTransferGroupId(Mockito.any());
    }

    @Test
    void breakTransferRejectedWhenNotAllGroupAccountsAccessible() {
        // Одна половина на счёте A (доступен), вторая — на счёте C (недоступен пользователю).
        Account accountC = account(30L, "Чужой счёт");
        UUID groupId = UUID.randomUUID();
        Operation debit = operation(1L, -5000, "Списание", LocalDate.of(2026, 6, 1), accountA, "TRANSFER");
        debit.setTransferGroupId(groupId);
        Operation credit = operation(2L, 5000, "Зачисление", LocalDate.of(2026, 6, 1), accountC, "TRANSFER");
        credit.setTransferGroupId(groupId);

        Mockito.when(operationRepository.findById(1L)).thenReturn(java.util.Optional.of(debit));
        Mockito.when(operationRepository.findByTransferGroupId(groupId))
                .thenReturn(List.of(debit, credit));
        Mockito.when(accountOwnerRepository.existsByAccountIdAndUserId(accountC.getId(), userId))
                .thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> matcher.breakTransfer(1L, userId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("владелец всех счетов группы");

        // Ничего не изменилось.
        assertThat(debit.getType()).isEqualTo("TRANSFER");
        assertThat(credit.getType()).isEqualTo("TRANSFER");
        assertThat(debit.getTransferGroupId()).isEqualTo(groupId);
        Mockito.verify(operationRepository, Mockito.never()).save(Mockito.any());
    }

    // ---------- 4.6.2 п.7 / 4.7.2: повторный импорт не ломает перевод ----------

    @Test
    void reimportOfSingleAccountStillMatchesTransfer() {
        // Полноценный повторный импорт через ImportService: операции хранятся в памяти,
        // повторный поиск переводов читает актуальное состояние «БД».
        OperationRepository ops = Mockito.mock(OperationRepository.class);
        TransferGroupRepository groups = Mockito.mock(TransferGroupRepository.class);
        AccountOwnerRepository owners = Mockito.mock(AccountOwnerRepository.class);
        org.example.personalfinance.account.repository.AccountRepository accounts =
                Mockito.mock(org.example.personalfinance.account.repository.AccountRepository.class);
        org.example.personalfinance.importcsv.repository.ImportBatchRepository batches =
                Mockito.mock(org.example.personalfinance.importcsv.repository.ImportBatchRepository.class);

        List<Operation> db = new ArrayList<>();
        long[] nextId = {1L};

        Mockito.when(accounts.findByIdAndOwner(accountA.getId(), userId))
                .thenReturn(java.util.Optional.of(accountA));
        Mockito.when(accounts.findByIdAndOwner(accountB.getId(), userId))
                .thenReturn(java.util.Optional.of(accountB));

        // Слияние дня читает операции дня по счёту из «БД».
        Mockito.when(ops.findByAccountAndDate(Mockito.eq(userId), Mockito.anyLong(), Mockito.any(LocalDate.class)))
                .thenAnswer(inv -> {
                    Long accountId = inv.getArgument(1);
                    LocalDate day = inv.getArgument(2);
                    return db.stream()
                            .filter(o -> o.getAccount().getId().equals(accountId)
                                    && o.getOperationDate().equals(day))
                            .toList();
                });
        // Кандидаты на перевод — только операции без привязки к переводу.
        Mockito.when(ops.findUnassignedForTransfer(userId))
                .thenAnswer(inv -> db.stream()
                        .filter(o -> o.getTransferGroupId() == null && !"TRANSFER".equals(o.getType()))
                        .toList());
        Mockito.when(ops.save(Mockito.any(Operation.class))).thenAnswer(inv -> {
            Operation op = inv.getArgument(0);
            if (op.getId() == null) {
                op.setId(nextId[0]++);
                db.add(op);
            }
            return op;
        });
        Mockito.when(groups.save(Mockito.any(TransferGroup.class))).thenAnswer(inv -> {
            TransferGroup g = inv.getArgument(0);
            if (g.getId() == null) {
                g.setId(UUID.randomUUID());
            }
            return g;
        });
        Mockito.when(batches.save(Mockito.any())).thenAnswer(inv -> inv.getArgument(0));

        TransferMatcher realMatcher = new TransferMatcher(ops, groups, owners);
        org.example.personalfinance.importcsv.service.ImportService importService =
                new org.example.personalfinance.importcsv.service.ImportService(
                        batches, ops, accounts, realMatcher,
                        Mockito.mock(org.example.personalfinance.importcsv.service.DayLock.class));

        // Первый импорт: списание с кошелька и зачисление на карту → перевод найден.
        importService.importCsv(userId, accountA.getId(), "wallet.csv",
                "date;amount;description\n2026-06-01;-5000.00;Перевод на карту\n");
        importService.importCsv(userId, accountB.getId(), "card.csv",
                "date;amount;description\n2026-06-01;5000.00;Перевод с кошелька\n");

        assertThat(db).hasSize(2);
        assertThat(db).allSatisfy(op -> assertThat(op.getType()).isEqualTo("TRANSFER"));
        UUID groupId = db.get(0).getTransferGroupId();
        assertThat(groupId).isNotNull();
        assertThat(db.get(1).getTransferGroupId()).isEqualTo(groupId);

        // Повторный импорт выписки только по одному счёту: дублей нет, перевод остаётся TRANSFER.
        org.example.personalfinance.importcsv.service.ImportService.ImportResult reimport =
                importService.importCsv(userId, accountA.getId(), "wallet.csv",
                        "date;amount;description\n2026-06-01;-5000.00;Перевод на карту\n");
        assertThat(reimport.added()).isZero();

        assertThat(db).hasSize(2);
        assertThat(db).allSatisfy(op -> {
            assertThat(op.getType()).isEqualTo("TRANSFER");
            assertThat(op.getTransferGroupId()).isEqualTo(groupId);
        });
    }

    // ---------- helpers ----------

    private static Account account(Long id, String name) {
        Account a = new Account();
        a.setId(id);
        a.setName(name);
        return a;
    }

    private static Operation operation(Long id, long amount, String description,
                                       LocalDate date, Account account, String type) {
        Operation op = new Operation();
        op.setId(id);
        op.setAccount(account);
        op.setAmount(BigDecimal.valueOf(amount));
        op.setDescription(description);
        op.setOperationDate(date);
        op.setType(type);
        return op;
    }
}
