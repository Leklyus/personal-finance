package org.example.personalfinance.importcsv.repository;

import org.example.personalfinance.importcsv.entity.ImportBatch;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ImportBatchRepository extends JpaRepository<ImportBatch, Long> {

    List<ImportBatch> findByUserIdOrderByImportedAtDesc(Long userId);
}
