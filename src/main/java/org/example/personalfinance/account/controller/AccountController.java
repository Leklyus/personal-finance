package org.example.personalfinance.account.controller;

import org.example.personalfinance.account.entity.AccountOwner;
import org.example.personalfinance.account.repository.AccountBalanceView;
import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.security.CurrentUserService;
import org.example.personalfinance.user.entity.User;
import org.example.personalfinance.user.service.UserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Controller
@RequestMapping("/accounts")
public class AccountController {

    /**
     * Строка списка счетов: остаток по операциям + владельцы (email).
     */
    public record AccountRow(Long id, String name, String type, BigDecimal balance,
                             List<OwnerRow> owners) {}

    public record OwnerRow(Long userId, String email) {}

    private final AccountService accountService;
    private final UserService userService;
    private final CurrentUserService currentUserService;

    public AccountController(AccountService accountService,
                             UserService userService,
                             CurrentUserService currentUserService) {
        this.accountService = accountService;
        this.userService = userService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String list(Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth);
        List<AccountBalanceView> accounts = accountService.findWithBalanceByUserId(userId);
        List<AccountRow> rows = new ArrayList<>();
        for (AccountBalanceView view : accounts) {
            List<OwnerRow> owners = accountService.findOwners(view.getId()).stream()
                    .map(this::toOwnerRow)
                    .toList();
            rows.add(new AccountRow(view.getId(), view.getName(), view.getType(),
                    view.getBalance(), owners));
        }
        model.addAttribute("accounts", rows);
        model.addAttribute("currentUserId", userId);
        return "accounts/list";
    }

    private OwnerRow toOwnerRow(AccountOwner owner) {
        String email = userService.findById(owner.getUserId())
                .map(User::getEmail)
                .orElse("#" + owner.getUserId());
        return new OwnerRow(owner.getUserId(), email);
    }

    @PostMapping
    public String create(Authentication auth,
                         @RequestParam String name,
                         @RequestParam String type,
                         RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            accountService.create(userId, name, type);
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/accounts";
    }

    @PutMapping("/{id}")
    public String update(@PathVariable Long id,
                         Authentication auth,
                         @RequestParam String name,
                         @RequestParam String type) {
        Long userId = currentUserService.requireUserId(auth);
        accountService.update(id, userId, name, type);
        return "redirect:/accounts";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id,
                         Authentication auth,
                         RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            accountService.delete(id, userId);
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/accounts";
    }

    /**
     * Поделиться счётом: добавить второго владельца по email (SPEC 4.3, 4.9).
     */
    @PostMapping("/{id}/owners")
    public String share(@PathVariable Long id,
                        @RequestParam String email,
                        Authentication auth,
                        RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            accountService.share(id, userId, email);
            redirectAttributes.addFlashAttribute("message", "Владелец добавлен");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/accounts";
    }

    /**
     * Снять владельца счёта (SPEC 4.3, 4.9).
     */
    @PostMapping("/{id}/owners/{ownerUserId}/remove")
    public String unshare(@PathVariable Long id,
                          @PathVariable Long ownerUserId,
                          Authentication auth,
                          RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            accountService.unshare(id, userId, ownerUserId);
            redirectAttributes.addFlashAttribute("message", "Владелец удалён");
        } catch (RuntimeException ex) {
            redirectAttributes.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/accounts";
    }
}
