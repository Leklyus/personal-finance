package org.example.personalfinance.account.service;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.entity.AccountOwner;
import org.example.personalfinance.account.repository.AccountBalanceView;
import org.example.personalfinance.account.repository.AccountOwnerRepository;
import org.example.personalfinance.account.repository.AccountRepository;
import org.example.personalfinance.user.entity.User;
import org.example.personalfinance.user.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

@Service
public class AccountService {

    /** Лимит владельцев счёта (SPEC 4.3, 4.12). */
    static final int MAX_OWNERS = 2;

    private final AccountRepository accountRepository;
    private final AccountOwnerRepository accountOwnerRepository;
    private final UserRepository userRepository;

    public AccountService(AccountRepository accountRepository,
                          AccountOwnerRepository accountOwnerRepository,
                          UserRepository userRepository) {
        this.accountRepository = accountRepository;
        this.accountOwnerRepository = accountOwnerRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public Account create(Long userId, String name, String type) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Название счёта не может быть пустым");
        }
        String trimmedName = name.trim();
        if (accountRepository.existsAccessibleByUserIdAndName(userId, trimmedName)) {
            throw new IllegalArgumentException("Счёт с названием \"" + trimmedName + "\" уже существует");
        }
        Account account = new Account();
        account.setName(trimmedName);
        account.setType(type);
        account = accountRepository.save(account);

        AccountOwner owner = new AccountOwner();
        owner.setAccountId(account.getId());
        owner.setUserId(userId);
        accountOwnerRepository.save(owner);

        return account;
    }

    /**
     * Счета, доступные пользователю (свои и общие) — по владению счётом (SPEC 4.1, 4.3).
     */
    @Transactional(readOnly = true)
    public List<Account> findByUserId(Long userId) {
        return accountRepository.findAccessibleByUserId(userId);
    }

    /**
     * Доступные счета с остатком, вычисленным по операциям (SPEC 4.3).
     */
    @Transactional(readOnly = true)
    public List<AccountBalanceView> findWithBalanceByUserId(Long userId) {
        return accountRepository.findWithBalanceByUserId(userId);
    }

    @Transactional(readOnly = true)
    public Optional<Account> findByIdAndUser(Long id, Long userId) {
        return accountRepository.findByIdAndOwner(id, userId);
    }

    @Transactional(readOnly = true)
    public boolean isOwner(Long accountId, Long userId) {
        return accountOwnerRepository.existsByAccountIdAndUserId(accountId, userId);
    }

    @Transactional
    public Account update(Long id, Long userId, String name, String type) {
        Account account = accountRepository.findByIdAndOwner(id, userId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found"));
        if (name != null && !name.isBlank()) {
            String trimmed = name.trim();
            if (accountRepository.existsAccessibleByUserIdAndNameExcept(userId, id, trimmed)) {
                throw new IllegalArgumentException("Счёт с названием \"" + trimmed + "\" уже существует");
            }
            account.setName(trimmed);
        }
        account.setType(type);
        return accountRepository.save(account);
    }

    @Transactional
    public void delete(Long id, Long userId) {
        Account account = accountRepository.findByIdAndOwner(id, userId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found"));
        if (!account.getOperations().isEmpty()) {
            throw new IllegalStateException("Нельзя удалить счёт с операциями");
        }
        accountOwnerRepository.deleteByAccountId(id);
        accountRepository.delete(account);
    }

    /**
     * Поделиться счётом с другим пользователем (по email), добавив его вторым владельцем.
     * Делиться может только владелец; нельзя с самим собой; лимит — не более двух владельцев (SPEC 4.3).
     */
    @Transactional
    public void share(Long accountId, Long ownerUserId, String targetEmail) {
        if (!accountOwnerRepository.existsByAccountIdAndUserId(accountId, ownerUserId)) {
            throw new IllegalArgumentException("Счёт не найден");
        }
        if (targetEmail == null || targetEmail.isBlank()) {
            throw new IllegalArgumentException("Укажите email второго владельца");
        }
        User target = userRepository.findByEmail(targetEmail.trim())
                .orElseThrow(() -> new IllegalArgumentException("Пользователь с email \"" + targetEmail + "\" не найден"));
        if (target.getId().equals(ownerUserId)) {
            throw new IllegalArgumentException("Нельзя поделиться счётом с самим собой");
        }
        if (accountOwnerRepository.existsByAccountIdAndUserId(accountId, target.getId())) {
            throw new IllegalArgumentException("Пользователь уже владеет этим счётом");
        }
        if (accountOwnerRepository.countByAccountId(accountId) >= MAX_OWNERS) {
            throw new IllegalArgumentException("У счёта не может быть больше " + MAX_OWNERS + " владельцев");
        }
        AccountOwner owner = new AccountOwner();
        owner.setAccountId(accountId);
        owner.setUserId(target.getId());
        accountOwnerRepository.save(owner);
    }

    /**
     * Снять владельца счёта. Снимать может только владелец; у счёта должен остаться
     * хотя бы один владелец (SPEC 4.3).
     */
    @Transactional
    public void unshare(Long accountId, Long ownerUserId, Long targetUserId) {
        if (!accountOwnerRepository.existsByAccountIdAndUserId(accountId, ownerUserId)) {
            throw new IllegalArgumentException("Счёт не найден");
        }
        if (!accountOwnerRepository.existsByAccountIdAndUserId(accountId, targetUserId)) {
            throw new IllegalArgumentException("Пользователь не является владельцем счёта");
        }
        if (accountOwnerRepository.countByAccountId(accountId) <= 1) {
            throw new IllegalArgumentException("У счёта должен остаться хотя бы один владелец");
        }
        accountOwnerRepository.deleteByAccountIdAndUserId(accountId, targetUserId);
    }

    /**
     * Владельцы счёта (для отображения в списке).
     */
    @Transactional(readOnly = true)
    public List<AccountOwner> findOwners(Long accountId) {
        return accountOwnerRepository.findByAccountId(accountId);
    }
}
