package org.example.personalfinance.transfer.service;

import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.example.personalfinance.transfer.entity.TransferGroup;
import org.example.personalfinance.transfer.repository.TransferGroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;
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
     */
    @Transactional
    public void matchTransfers(Long userId) {
        // Find all unassigned operations for the user
        // TODO: implement proper query to fetch candidates
        // For now, placeholder logic

        // Greedy matching:
        // 1. Sort by date difference (same date first)
        // 2. Match by |amount_A| = amount_B
        // 3. Create TransferGroup for each pair
    }

    /**
     * Разрывает пару переводов.
     */
    @Transactional
    public void breakTransfer(Long operationId) {
        Operation operation = operationRepository.findById(operationId)
                .orElseThrow(() -> new IllegalArgumentException("Operation not found"));

        if (operation.getType().equals("TRANSFER") && operation.getTransferGroupId() != null) {
            // Restore type based on amount sign
            operation.setType(operation.getAmount().compareTo(BigDecimal.ZERO) > 0 ? "INCOME" : "EXPENSE");
            operation.setTransferGroupId(null);
            operationRepository.save(operation);
        }
    }
}
