package org.example.personalfinance.transfer.service;

import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.transfer.entity.TransferGroup;
import org.example.personalfinance.transfer.repository.TransferGroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;

/**
 * Автоматический поиск пар переводов между своими счетами.
 * Критерии: |amount_A| = amount_B, разные счета, |date_A - date_B| <= 1.
 */
@Service
public class TransferMatcher {

    private static final int MAX_DAY_DIFFERENCE = 1;

    private final OperationRepository operationRepository;
    private final TransferGroupRepository transferGroupRepository;

    public TransferMatcher(OperationRepository operationRepository,
                           TransferGroupRepository transferGroupRepository) {
        this.operationRepository = operationRepository;
        this.transferGroupRepository = transferGroupRepository;
    }

    /**
     * Ищет и создаёт пары переводов для пользователя.
     *
     * <p>Алгоритм (жадный):
     * <ol>
     *   <li>Кандидаты — операции одного пользователя, ещё не привязанные к переводу.</li>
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
     */
    @Transactional
    public void breakTransfer(Long operationId) {
        Operation operation = operationRepository.findById(operationId)
                .orElseThrow(() -> new IllegalArgumentException("Operation not found"));

        if (!"TRANSFER".equals(operation.getType()) || operation.getTransferGroupId() == null) {
            return;
        }

        restoreGroup(operation.getUserId(), operation.getTransferGroupId());
    }

    /**
     * Распускает пары переводов целиком перед заменой дня при импорте.
     *
     * <p>Если удаляемая операция дня входила в пару перевода, вторая половина (на другом
     * счёте, возможно в другой день) осталась бы со {@code type = TRANSFER} и старым
     * {@code transfer_group_id} и никогда не попала бы в кандидаты
     * ({@code transfer_group_id IS NULL AND type <> 'TRANSFER'}). Поэтому пара распускается
     * целиком: обе операции возвращаются в {@code INCOME}/{@code EXPENSE}, привязка к группе
     * очищается. После вставки новых операций дня {@link #matchTransfers(Long)} соберёт
     * перевод заново.
     *
     * @param userId          владелец операций (поиск не выходит за пределы одного пользователя)
     * @param transferGroupIds идентификаторы групп переводов, затронутых заменой дня
     */
    @Transactional
    public void dissolveTransfers(Long userId, Collection<UUID> transferGroupIds) {
        if (transferGroupIds == null || transferGroupIds.isEmpty()) {
            return;
        }
        for (UUID groupId : transferGroupIds) {
            restoreGroup(userId, groupId);
        }
    }

    /**
     * Возвращает обе операции группы в обычный статус и удаляет саму группу перевода.
     */
    private void restoreGroup(Long userId, UUID transferGroupId) {
        List<Operation> group = operationRepository
                .findByUserIdAndTransferGroupId(userId, transferGroupId);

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
