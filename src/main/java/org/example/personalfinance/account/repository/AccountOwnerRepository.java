package org.example.personalfinance.account.repository;

import org.example.personalfinance.account.entity.AccountOwner;
import org.example.personalfinance.account.entity.AccountOwnerId;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AccountOwnerRepository extends JpaRepository<AccountOwner, AccountOwnerId> {

    List<AccountOwner> findByUserId(Long userId);

    List<AccountOwner> findByAccountId(Long accountId);

    boolean existsByAccountIdAndUserId(Long accountId, Long userId);

    long countByAccountId(Long accountId);

    void deleteByAccountIdAndUserId(Long accountId, Long userId);

    void deleteByAccountId(Long accountId);
}
