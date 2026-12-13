package org.example.personalfinance.account.controller;

import org.example.personalfinance.account.entity.Account;
import org.example.personalfinance.account.service.AccountService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Controller
@RequestMapping("/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @GetMapping
    public String list(Authentication auth, Model model) {
        Long userId = getCurrentUserId(auth);
        List<Account> accounts = accountService.findByUserId(userId);
        model.addAttribute("accounts", accounts);
        return "accounts/list";
    }

    @PostMapping
    public String create(Authentication auth,
                         @RequestParam String name,
                         @RequestParam String type) {
        Long userId = getCurrentUserId(auth);
        accountService.create(userId, name, type);
        return "redirect:/accounts";
    }

    @PutMapping("/{id}")
    public String update(@PathVariable Long id,
                         Authentication auth,
                         @RequestParam String name,
                         @RequestParam String type) {
        Long userId = getCurrentUserId(auth);
        accountService.update(id, userId, name, type);
        return "redirect:/accounts";
    }

    @DeleteMapping("/{id}")
    public String delete(@PathVariable Long id, Authentication auth) {
        Long userId = getCurrentUserId(auth);
        accountService.delete(id, userId);
        return "redirect:/accounts";
    }

    private Long getCurrentUserId(Authentication auth) {
        // TODO: resolve userId from SecurityContext
        return 1L;
    }
}
