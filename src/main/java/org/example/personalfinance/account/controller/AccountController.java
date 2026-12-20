package org.example.personalfinance.account.controller;

import org.example.personalfinance.account.repository.AccountBalanceView;
import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.util.List;

@Controller
@RequestMapping("/accounts")
public class AccountController {

    private final AccountService accountService;
    private final CurrentUserService currentUserService;

    public AccountController(AccountService accountService,
                             CurrentUserService currentUserService) {
        this.accountService = accountService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String list(Authentication auth, Model model) {
        Long userId = currentUserService.requireUserId(auth);
        List<AccountBalanceView> accounts = accountService.findWithBalanceByUserId(userId);
        model.addAttribute("accounts", accounts);
        return "accounts/list";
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
}
