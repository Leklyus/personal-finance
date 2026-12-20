package org.example.personalfinance.operation.repository;

import org.example.personalfinance.operation.entity.Operation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Доступ к операциям определяется владением их счётом ({@code account_owners}),
 * а не {@code user_id} операции (SPEC 4.1, 4.5). Все запросы фильтруются
 * подзапросом по доступным пользователю счетам.
 */
public interface OperationRepository extends JpaRepository<Operation, Long> {

    /** Подзапрос доступных пользователю счетов — общий для всех запросов ниже. */
    String ACCESSIBLE_ACCOUNT = "o.account.id IN "
            + "(SELECT ao.accountId FROM AccountOwner ao WHERE ao.userId = :userId)";

    @Query("SELECT o FROM Operation o WHERE " + ACCESSIBLE_ACCOUNT
           + " AND o.account.id = :accountId ORDER BY o.operationDate DESC")
    List<Operation> findByUserIdAndAccountIdOrderByOperationDateDesc(@Param("userId") Long userId,
                                                                     @Param("accountId") Long accountId);

    @Query("SELECT o FROM Operation o WHERE " + ACCESSIBLE_ACCOUNT
           + " ORDER BY o.operationDate DESC")
    List<Operation> findByUserIdOrderByOperationDateDesc(@Param("userId") Long userId);

    @Query("SELECT o FROM Operation o WHERE " + ACCESSIBLE_ACCOUNT
           + " AND o.operationDate >= :from AND o.operationDate <= :to "
           + "ORDER BY o.operationDate DESC")
    List<Operation> findByUserIdAndOperationDateBetweenOrderByOperationDateDesc(@Param("userId") Long userId,
                                                                                @Param("from") LocalDate from,
                                                                                @Param("to") LocalDate to);

    @Query("SELECT COALESCE(SUM(o.amount), 0) FROM Operation o " +
           "WHERE " + ACCESSIBLE_ACCOUNT + " AND o.type = 'INCOME' " +
           "AND o.operationDate >= :from AND o.operationDate <= :to")
    BigDecimal sumIncome(@Param("userId") Long userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("SELECT COALESCE(SUM(o.amount), 0) FROM Operation o " +
           "WHERE " + ACCESSIBLE_ACCOUNT + " AND o.type = 'EXPENSE' " +
           "AND o.operationDate >= :from AND o.operationDate <= :to")
    BigDecimal sumExpense(@Param("userId") Long userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("SELECT COALESCE(SUM(o.amount), 0) FROM Operation o " +
           "WHERE " + ACCESSIBLE_ACCOUNT + " AND o.category.id = :categoryId AND o.type = 'EXPENSE' " +
           "AND o.operationDate >= :from AND o.operationDate <= :to")
    BigDecimal sumExpenseByCategory(@Param("userId") Long userId,
                                    @Param("categoryId") Long categoryId,
                                    @Param("from") LocalDate from,
                                    @Param("to") LocalDate to);

    @Query("SELECT o FROM Operation o " +
           "WHERE " + ACCESSIBLE_ACCOUNT + " AND o.account.id = :accountId AND o.operationDate = :date")
    List<Operation> findByAccountAndDate(@Param("userId") Long userId,
                                          @Param("accountId") Long accountId,
                                          @Param("date") LocalDate date);

    @Query("SELECT c.name, SUM(o.amount), COUNT(o) FROM Operation o " +
           "LEFT JOIN o.category c " +
           "WHERE " + ACCESSIBLE_ACCOUNT + " AND o.type = :type " +
           "AND o.operationDate >= :from AND o.operationDate <= :to " +
           "GROUP BY c.name")
    List<Object[]> breakdownByCategory(@Param("userId") Long userId,
                                       @Param("type") String type,
                                       @Param("from") LocalDate from,
                                       @Param("to") LocalDate to);

    @Query("SELECT o FROM Operation o " +
           "WHERE " + ACCESSIBLE_ACCOUNT + " AND o.account.id = :accountId AND o.operationDate = :date " +
           "AND o.transferGroupId IS NULL")
    List<Operation> findTransferCandidates(@Param("userId") Long userId,
                                            @Param("accountId") Long accountId,
                                            @Param("date") LocalDate date);

    @Query("SELECT o FROM Operation o " +
           "WHERE " + ACCESSIBLE_ACCOUNT + " AND o.transferGroupId IS NULL AND o.type <> 'TRANSFER' " +
           "ORDER BY o.operationDate, o.id")
    List<Operation> findUnassignedForTransfer(@Param("userId") Long userId);

    /**
     * Все операции группы перевода. Доступ проверяется отдельно — владением
     * счетами группы (SPEC 4.7.1).
     */
    List<Operation> findByTransferGroupId(UUID transferGroupId);
}
