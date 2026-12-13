package org.example.personalfinance.operation.repository;

import org.example.personalfinance.operation.entity.Operation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface OperationRepository extends JpaRepository<Operation, Long> {

    List<Operation> findByUserIdAndAccountIdOrderByOperationDateDesc(Long userId, Long accountId);

    List<Operation> findByUserIdAndTransferGroupId(Long userId, UUID transferGroupId);

    List<Operation> findByUserIdOrderByOperationDateDesc(Long userId);

    List<Operation> findByUserIdAndOperationDateBetweenOrderByOperationDateDesc(Long userId, LocalDate from, LocalDate to);

    @Query("SELECT COALESCE(SUM(o.amount), 0) FROM Operation o " +
           "WHERE o.userId = :userId AND o.type = 'INCOME' " +
           "AND o.operationDate >= :from AND o.operationDate <= :to")
    BigDecimal sumIncome(@Param("userId") Long userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("SELECT COALESCE(SUM(o.amount), 0) FROM Operation o " +
           "WHERE o.userId = :userId AND o.type = 'EXPENSE' " +
           "AND o.operationDate >= :from AND o.operationDate <= :to")
    BigDecimal sumExpense(@Param("userId") Long userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("SELECT COALESCE(SUM(o.amount), 0) FROM Operation o " +
           "WHERE o.userId = :userId AND o.category.id = :categoryId AND o.type = 'EXPENSE' " +
           "AND o.operationDate >= :from AND o.operationDate <= :to")
    BigDecimal sumExpenseByCategory(@Param("userId") Long userId,
                                    @Param("categoryId") Long categoryId,
                                    @Param("from") LocalDate from,
                                    @Param("to") LocalDate to);

    @Query("SELECT o FROM Operation o " +
           "WHERE o.userId = :userId AND o.account.id = :accountId AND o.operationDate = :date")
    List<Operation> findByAccountAndDate(@Param("userId") Long userId,
                                          @Param("accountId") Long accountId,
                                          @Param("date") LocalDate date);

    @Query("SELECT c.name, SUM(o.amount), COUNT(o) FROM Operation o " +
           "LEFT JOIN o.category c " +
           "WHERE o.userId = :userId AND o.type = :type " +
           "AND o.operationDate >= :from AND o.operationDate <= :to " +
           "GROUP BY c.name")
    List<Object[]> breakdownByCategory(@Param("userId") Long userId,
                                       @Param("type") String type,
                                       @Param("from") LocalDate from,
                                       @Param("to") LocalDate to);

    @Query("SELECT o FROM Operation o " +
           "WHERE o.userId = :userId AND o.account.id = :accountId AND o.operationDate = :date " +
           "AND o.transferGroupId IS NULL")
    List<Operation> findTransferCandidates(@Param("userId") Long userId,
                                            @Param("accountId") Long accountId,
                                            @Param("date") LocalDate date);

    @Query("SELECT o FROM Operation o " +
           "WHERE o.userId = :userId AND o.transferGroupId IS NULL AND o.type <> 'TRANSFER' " +
           "ORDER BY o.operationDate, o.id")
    List<Operation> findUnassignedForTransfer(@Param("userId") Long userId);
}
