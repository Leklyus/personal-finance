package org.example.personalfinance.account.entity;

import java.io.Serializable;
import java.util.Objects;

/**
 * Составной ключ владения счётом: {@code (account_id, user_id)}.
 */
public class AccountOwnerId implements Serializable {

    private Long accountId;
    private Long userId;

    public AccountOwnerId() {
    }

    public AccountOwnerId(Long accountId, Long userId) {
        this.accountId = accountId;
        this.userId = userId;
    }

    public Long getAccountId() { return accountId; }
    public void setAccountId(Long accountId) { this.accountId = accountId; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof AccountOwnerId that)) {
            return false;
        }
        return Objects.equals(accountId, that.accountId) && Objects.equals(userId, that.userId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(accountId, userId);
    }
}
