package org.example.personalfinance.transfer;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.repository.AccountOwnerRepository;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.transfer.entity.TransferGroup;
import org.example.personalfinance.transfer.repository.TransferGroupRepository;
import org.example.personalfinance.transfer.service.TransferMatcher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Базовые критерии поиска пар переводов (см. SPEC 4.7.2):
 * |amount_A| = amount_B, разные счета, |date_A - date_B| <= 1.
 */
class TransferMatcherTest {

    private final Long userId = 1L;

    private OperationRepository operationRepository;
    private TransferGroupRepository transferGroupRepository;
    private AccountOwnerRepository accountOwnerRepository;
    private TransferMatcher matcher;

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

        Mockito.when(transferGroupRepository.save(Mockito.any(TransferGroup.class)))
                .thenAnswer(inv -> {
                    TransferGroup group = inv.getArgument(0);
                    if (group.getId() == null) {
                        group.setId(UUID.randomUUID());
                    }
                    return group;
                });
    }

    @Test
    void shouldMatchTransfersWithSameDate() {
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
    void shouldMatchTransfersWithOneDayDifference() {
        Operation debit = operation(1L, -3000, "Списание", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation credit = operation(2L, 3000, "Зачисление", LocalDate.of(2026, 6, 2), accountB, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, credit)));

        matcher.matchTransfers(userId);

        assertThat(debit.getType()).isEqualTo("TRANSFER");
        assertThat(credit.getType()).isEqualTo("TRANSFER");
        assertThat(debit.getTransferGroupId()).isNotNull();
        assertThat(debit.getTransferGroupId()).isEqualTo(credit.getTransferGroupId());
    }

    @Test
    void shouldNotMatchDifferentAmounts() {
        Operation debit = operation(1L, -3000, "Списание", LocalDate.of(2026, 6, 1), accountA, "EXPENSE");
        Operation credit = operation(2L, 2500, "Зачисление", LocalDate.of(2026, 6, 1), accountB, "INCOME");
        Mockito.when(operationRepository.findUnassignedForTransfer(userId))
                .thenReturn(new ArrayList<>(List.of(debit, credit)));

        matcher.matchTransfers(userId);

        assertThat(debit.getType()).isEqualTo("EXPENSE");
        assertThat(credit.getType()).isEqualTo("INCOME");
        assertThat(debit.getTransferGroupId()).isNull();
        assertThat(credit.getTransferGroupId()).isNull();
        Mockito.verify(transferGroupRepository, Mockito.never()).save(Mockito.any(TransferGroup.class));
    }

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
