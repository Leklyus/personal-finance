package org.example.personalfinance.transfer.service;

import org.example.personalfinance.account.repository.AccountOwnerRepository;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.transfer.entity.TransferGroup;
import org.example.personalfinance.transfer.repository.TransferGroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;

/**
 * Автоматический поиск пар переводов между доступными пользователю счетами.
 * Критерии: |amount_A| = amount_B, разные счета, |date_A - date_B| <= 1.
 */
@Service
public class TransferMatcher {

    private static final int MAX_DAY_DIFFERENCE = 1;

    private final OperationRepository operationRepository;
    private final TransferGroupRepository transferGroupRepository;
    private final AccountOwnerRepository accountOwnerRepository;

    public TransferMatcher(OperationRepository operationRepository,
                           TransferGroupRepository transferGroupRepository,
                           AccountOwnerRepository accountOwnerRepository) {
        this.operationRepository = operationRepository;
        this.transferGroupRepository = transferGroupRepository;
        this.accountOwnerRepository = accountOwnerRepository;
    }

    /**
     * Ищет и создаёт пары переводов для пользователя.
     *
     * <p>Алгоритм (жадный):
     * <ol>
     *   <li>Кандидаты — операции по доступным пользователю счетам, ещё не привязанные к переводу.</li>
     *   <li>Пара: списание (amount &lt; 0) и зачисление (amount &gt; 0) по <b>разным</b> счетам,
     *       с равными по модулю суммами и разницей дат не более 1 дня.</li>
     *   <li>Сначала сопоставляются пары с одинаковой датой, затем — с разницей в 1 день;
     *       при неоднозначности — по минимальной разнице дат, затем по порядку id.</li>
     * </ol>
     */
    @Transactional
    public void matchTransfers(Long userId) {
        List<Operation> candidates = operationRepository.findUnassignedForTransfer(userId);

        List<Operation> debits = new ArrayList<>();
        List<Operation> credits = new ArrayList<>();
        for (Operation op : candidates) {
            if (op.getAmount().compareTo(BigDecimal.ZERO) < 0) {
                debits.add(op);
            } else if (op.getAmount().compareTo(BigDecimal.ZERO) > 0) {
                credits.add(op);
            }
        }

        // Все возможные пары-кандидаты, отсортированные по критериям жадного сопоставления:
        // 1) разница дат (0 раньше 1), 2) суммарный id (стабильный порядок).
        record CandidatePair(Operation debit, Operation credit, int dayDiff) {}
        List<CandidatePair> pairs = new ArrayList<>();

        for (Operation debit : debits) {
            for (Operation credit : credits) {
                if (Objects.equals(debit.getAccount().getId(), credit.getAccount().getId())) {
                    continue;
                }
                if (debit.getAmount().abs().compareTo(credit.getAmount()) != 0) {
                    continue;
                }
                long diff = Math.abs(debit.getOperationDate().toEpochDay()
                        - credit.getOperationDate().toEpochDay());
                if (diff > MAX_DAY_DIFFERENCE) {
                    continue;
                }
                pairs.add(new CandidatePair(debit, credit, (int) diff));
            }
        }

        pairs.sort(Comparator
                .comparingInt(CandidatePair::dayDiff)
                .thenComparingLong(p -> p.debit().getId())
                .thenComparingLong(p -> p.credit().getId()));

        Set<Long> used = new HashSet<>();
        for (CandidatePair pair : pairs) {
            if (used.contains(pair.debit().getId()) || used.contains(pair.credit().getId())) {
                continue;
            }

            TransferGroup group = new TransferGroup();
            group.setUserId(userId);
            group = transferGroupRepository.save(group);

            markAsTransfer(pair.debit(), group.getId());
            markAsTransfer(pair.credit(), group.getId());

            used.add(pair.debit().getId());
            used.add(pair.credit().getId());
        }
    }

    private void markAsTransfer(Operation operation, UUID transferGroupId) {
        operation.setType("TRANSFER");
        operation.setTransferGroupId(transferGroupId);
        operation.setCategory(null);
        operationRepository.save(operation);
    }

    /**
     * Разрывает пару переводов: обе операции возвращаются в статус INCOME/EXPENSE,
     * transfer_group_id очищается.
     *
     * <p>Разорвать пару может <b>только владелец всех счетов группы</b>. Если хотя бы
     * один счёт пары недоступен пользователю, разрыв запрещён (изоляция данных,
     * SPEC 4.7.1).
     *
     * @throws IllegalArgumentException если операция не найдена, не является переводом
     *                                  или не все счета группы доступны пользователю
     */
    @Transactional
    public void breakTransfer(Long operationId, Long userId) {
        Operation operation = operationRepository.findById(operationId)
                .orElseThrow(() -> new IllegalArgumentException("Operation not found"));

        if (operation.getAccount() == null
                || !accountOwnerRepository.existsByAccountIdAndUserId(
                        operation.getAccount().getId(), userId)) {
            throw new IllegalArgumentException("Operation not found");
        }

        if (!"TRANSFER".equals(operation.getType()) || operation.getTransferGroupId() == null) {
            return;
        }

        restoreGroup(userId, operation.getTransferGroupId());
    }

    /**
     * Возвращает обе операции группы в обычный статус и удаляет саму группу перевода.
     * Требует, чтобы пользователь владел <b>всеми</b> счетами группы (SPEC 4.7.1).
     */
    private void restoreGroup(Long userId, UUID transferGroupId) {
        List<Operation> group = operationRepository.findByTransferGroupId(transferGroupId);

        for (Operation op : group) {
            if (op.getAccount() == null
                    || !accountOwnerRepository.existsByAccountIdAndUserId(
                            op.getAccount().getId(), userId)) {
                throw new IllegalArgumentException(
                        "Разорвать перевод может только владелец всех счетов группы");
            }
        }

        for (Operation op : group) {
            op.setType(op.getAmount().compareTo(BigDecimal.ZERO) > 0 ? "INCOME" : "EXPENSE");
            op.setTransferGroupId(null);
            operationRepository.save(op);
        }
        // Сброс FK у операций должен уйти в БД до удаления группы перевода.
        operationRepository.flush();

        transferGroupRepository.deleteById(transferGroupId);
    }
}
