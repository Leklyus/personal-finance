package org.example.personalfinance.account.repository;

import org.example.personalfinance.account.entity.Account;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long> {

    /**
     * Счета, доступные пользователю (свои и общие), по владению ({@code account_owners}).
     */
    @Query("SELECT a FROM Account a "
           + "WHERE EXISTS (SELECT 1 FROM AccountOwner ao "
           + "WHERE ao.accountId = a.id AND ao.userId = :userId) "
           + "ORDER BY a.createdAt DESC")
    List<Account> findAccessibleByUserId(@Param("userId") Long userId);

    /**
     * Доступные пользователю счета с остатком, вычисленным по операциям (SPEC 4.3).
     * Остаток — сумма сумм всех операций счёта (включая переводы: они физически
     * меняют остаток счёта). Счета без операций дают 0.
     */
    @Query("SELECT a.id AS id, a.name AS name, a.type AS type, "
           + "COALESCE(SUM(o.amount), 0) AS balance, a.createdAt AS createdAt "
           + "FROM Account a LEFT JOIN a.operations o "
           + "WHERE EXISTS (SELECT 1 FROM AccountOwner ao "
           + "WHERE ao.accountId = a.id AND ao.userId = :userId) "
           + "GROUP BY a.id, a.name, a.type, a.createdAt "
           + "ORDER BY a.createdAt DESC")
    List<AccountBalanceView> findWithBalanceByUserId(@Param("userId") Long userId);

    /**
     * Счёт, если пользователь владеет им (доступ = владение, SPEC 4.1).
     */
    @Query("SELECT a FROM Account a "
           + "WHERE a.id = :id AND EXISTS (SELECT 1 FROM AccountOwner ao "
           + "WHERE ao.accountId = a.id AND ao.userId = :userId)")
    Optional<Account> findByIdAndOwner(@Param("id") Long id, @Param("userId") Long userId);

    @Query("SELECT COUNT(a) > 0 FROM Account a "
           + "WHERE a.id = :id AND EXISTS (SELECT 1 FROM AccountOwner ao "
           + "WHERE ao.accountId = a.id AND ao.userId = :userId)")
    boolean existsByIdAndOwner(@Param("id") Long id, @Param("userId") Long userId);

    /**
     * Имя счёта уникально «в рамках доступных пользователю счетов» (SPEC 4.3).
     * Жёсткий UNIQUE (user_id, name) невозможен: у счёта несколько владельцев.
     */
    @Query("SELECT COUNT(a) > 0 FROM Account a "
           + "WHERE a.name = :name AND EXISTS (SELECT 1 FROM AccountOwner ao "
           + "WHERE ao.accountId = a.id AND ao.userId = :userId)")
    boolean existsAccessibleByUserIdAndName(@Param("userId") Long userId, @Param("name") String name);

    @Query("SELECT COUNT(a) > 0 FROM Account a "
           + "WHERE a.id <> :id AND a.name = :name AND EXISTS (SELECT 1 FROM AccountOwner ao "
           + "WHERE ao.accountId = a.id AND ao.userId = :userId)")
    boolean existsAccessibleByUserIdAndNameExcept(@Param("userId") Long userId,
                                                  @Param("id") Long id,
                                                  @Param("name") String name);
}
