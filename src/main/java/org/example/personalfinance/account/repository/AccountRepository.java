package org.example.personalfinance.account.repository;

import org.example.personalfinance.account.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long> {

    List<Account> findByUserIdOrderByCreatedAtDesc(Long userId);

    /**
     * Счета пользователя с остатком, вычисленным по операциям (SPEC 4.3).
     * Остаток — сумма сумм всех операций счёта (включая переводы: они физически
     * меняют остаток счёта). Счета без операций дают 0.
     */
    @Query("SELECT a.id AS id, a.name AS name, a.type AS type, "
           + "COALESCE(SUM(o.amount), 0) AS balance, a.createdAt AS createdAt "
           + "FROM Account a LEFT JOIN a.operations o "
           + "WHERE a.userId = :userId "
           + "GROUP BY a.id, a.name, a.type, a.createdAt "
           + "ORDER BY a.createdAt DESC")
    List<AccountBalanceView> findWithBalanceByUserId(@Param("userId") Long userId);

    Optional<Account> findByIdAndUserId(Long id, Long userId);

    boolean existsByIdAndUserId(Long id, Long userId);

    boolean existsByUserIdAndName(Long userId, String name);
}
