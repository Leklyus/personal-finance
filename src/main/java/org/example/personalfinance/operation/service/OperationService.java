package org.example.personalfinance.operation.service;

import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

@Service
public class OperationService {

    private final OperationRepository operationRepository;

    public OperationService(OperationRepository operationRepository) {
        this.operationRepository = operationRepository;
    }

    @Transactional(readOnly = true)
    public List<Operation> findByUserIdAndAccount(Long userId, Long accountId) {
        if (accountId == null) {
            return operationRepository.findByUserIdOrderByOperationDateDesc(userId);
        }
        return operationRepository.findByUserIdAndAccountIdOrderByOperationDateDesc(userId, accountId);
    }

    @Transactional(readOnly = true)
    public List<Operation> findByUserIdAndMonth(Long userId, String yearMonth) {
        String from = yearMonth + "-01";
        // Simplified — would need proper month-end calculation
        String to = yearMonth + "-31";
        return operationRepository.findByUserIdAndOperationDateBetweenOrderByOperationDateDesc(
                userId, java.time.LocalDate.parse(from), java.time.LocalDate.parse(to));
    }

    @Transactional
    public Optional<Operation> findByIdAndUser(Long id, Long userId) {
        return operationRepository.findById(id)
                .filter(op -> op.getUserId().equals(userId));
    }

    @Transactional
    public Operation updateCategoryAndDescription(Long id, Long userId,
                                                     Long categoryId, String description) {
        Operation operation = operationRepository.findById(id)
                .filter(op -> op.getUserId().equals(userId))
                .orElseThrow(() -> new IllegalArgumentException("Operation not found"));
        if (categoryId != null) {
            operation.setCategory(null); // TODO: set category by id
        }
        if (description != null) {
            operation.setDescription(description);
        }
        return operationRepository.save(operation);
    }
}
