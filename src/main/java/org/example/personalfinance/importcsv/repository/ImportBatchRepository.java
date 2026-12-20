package org.example.personalfinance.importcsv.repository;

import org.example.personalfinance.importcsv.entity.ImportBatch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;

public interface ImportBatchRepository extends JpaRepository<ImportBatch, Long> {

    /**
     * Импортёр (аудит) — личная сущность: {@code user_id} фиксирует, кто импортировал.
     */
    List<ImportBatch> findByUserIdOrderByImportedAtDesc(Long userId);

    /**
     * История импортов по доступным пользователю счетам (своим и общим):
     * оба владельца счёта видят историю импортов по нему (SPEC 4.1, 4.3).
     */
    @Query("SELECT b FROM ImportBatch b WHERE b.accountId IN "
           + "(SELECT ao.accountId FROM AccountOwner ao WHERE ao.userId = :userId) "
           + "ORDER BY b.importedAt DESC")
    List<ImportBatch> findAccessibleByUserId(@Param("userId") Long userId);
}
