package org.example.personalfinance.account.service;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.repository.AccountBalanceView;
import org.example.personalfinance.account.repository.AccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

@Service
public class AccountService {

    private final AccountRepository accountRepository;

    public AccountService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional
    public Account create(Long userId, String name, String type) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Название счёта не может быть пустым");
        }
        String trimmedName = name.trim();
        if (accountRepository.existsByUserIdAndName(userId, trimmedName)) {
            throw new IllegalArgumentException("Счёт с названием \"" + trimmedName + "\" уже существует");
        }
        Account account = new Account();
        account.setUserId(userId);
        account.setName(trimmedName);
        account.setType(type);
        return accountRepository.save(account);
    }

    @Transactional(readOnly = true)
    public List<Account> findByUserId(Long userId) {
        return accountRepository.findByUserIdOrderByCreatedAtDesc(userId);
    }

    /**
     * Счета пользователя с остатком, вычисленным по операциям (SPEC 4.3).
     * Используется для отображения списка счетов, где остаток не хранится в БД,
     * а считается как сумма операций счёта.
     */
    @Transactional(readOnly = true)
    public List<AccountBalanceView> findWithBalanceByUserId(Long userId) {
        return accountRepository.findWithBalanceByUserId(userId);
    }

    @Transactional(readOnly = true)
    public Optional<Account> findByIdAndUser(Long id, Long userId) {
        return accountRepository.findByIdAndUserId(id, userId);
    }

    @Transactional
    public Account update(Long id, Long userId, String name, String type) {
        Account account = accountRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found"));
        account.setName(name);
        account.setType(type);
        return accountRepository.save(account);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        Account account = accountRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found"));
        if (!account.getOperations().isEmpty()) {
            throw new IllegalStateException("Нельзя удалить счёт с операциями");
        }
        accountRepository.delete(account);
    }
}
