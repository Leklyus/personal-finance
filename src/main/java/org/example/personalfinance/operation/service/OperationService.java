package org.example.personalfinance.operation.service;

import org.example.personalfinance.category.entity.Category;
import org.example.personalfinance.category.repository.CategoryRepository;
import org.example.personalfinance.operation.entity.Operation;
import org.example.personalfinance.operation.repository.OperationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

@Service
public class OperationService {

    private final OperationRepository operationRepository;
    private final CategoryRepository categoryRepository;

    public OperationService(OperationRepository operationRepository,
                            CategoryRepository categoryRepository) {
        this.operationRepository = operationRepository;
        this.categoryRepository = categoryRepository;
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

    /**
     * Ручная разметка операции после импорта: назначает/меняет категорию и описание.
     * Изменять сумму, дату или счёт запрещено (данные должны соответствовать выписке).
     *
     * @param categoryId новая категория (владение проверяется); {@code null} — очистить категорию
     */
    @Transactional
    public Operation updateCategoryAndDescription(Long id, Long userId,
                                                     Long categoryId, String description) {
        Operation operation = operationRepository.findById(id)
                .filter(op -> op.getUserId().equals(userId))
                .orElseThrow(() -> new IllegalArgumentException("Operation not found"));
        if (categoryId != null) {
            Category category = categoryRepository.findByIdAndUserId(categoryId, userId)
                    .orElseThrow(() -> new IllegalArgumentException("Категория не найдена"));
            operation.setCategory(category);
        } else {
            operation.setCategory(null);
        }
        if (description != null) {
            operation.setDescription(description);
        }
        return operationRepository.save(operation);
    }
}
