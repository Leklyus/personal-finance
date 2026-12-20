package org.example.personalfinance.account.entity;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Владение счётом — единственный источник правды о том, кому доступен счёт
 * (SPEC 4.3). У счёта может быть несколько владельцев (не более двух).
 */
@Entity
@Table(name = "account_owners")
@IdClass(AccountOwnerId.class)
public class AccountOwner {

    @Id
    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Id
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    public Long getAccountId() { return accountId; }
    public void setAccountId(Long accountId) { this.accountId = accountId; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
