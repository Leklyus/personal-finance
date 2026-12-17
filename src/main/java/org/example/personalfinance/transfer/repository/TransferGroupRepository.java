package org.example.personalfinance.transfer.repository;

import org.example.personalfinance.transfer.entity.TransferGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface TransferGroupRepository extends JpaRepository<TransferGroup, UUID> {

    List<TransferGroup> findByUserIdOrderByCreatedAtDesc(Long userId);
}
