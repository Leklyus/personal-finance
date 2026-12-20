package org.example.personalfinance.account.repository;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Проекция счёта вместе с вычисленным по операциям остатком.
 * Остаток — сумма сумм всех операций счёта (SPEC 4.3).
 */
public interface AccountBalanceView {

    Long getId();

    String getName();

    String getType();

    BigDecimal getBalance();

    LocalDateTime getCreatedAt();
}
