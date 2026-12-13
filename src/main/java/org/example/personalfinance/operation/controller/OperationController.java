package org.example.personalfinance.operation.controller;

import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.operation.service.OperationService;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/operations")
public class OperationController {

    private final OperationService operationService;
    private final AccountService accountService;
    private final CurrentUserService currentUserService;

    public OperationController(OperationService operationService,
                               AccountService accountService,
                               CurrentUserService currentUserService) {
        this.operationService = operationService;
        this.accountService = accountService;
        this.currentUserService = currentUserService;
    }

    @GetMapping
    public String list(@RequestParam(required = false) Long accountId,
                       @RequestParam(required = false) String month,
                       Authentication auth,
                       Model model) {
        Long userId = currentUserService.requireUserId(auth);
        model.addAttribute("operations", operationService.findByUserIdAndAccount(userId, accountId));
        model.addAttribute("accounts", accountService.findByUserId(userId));
        model.addAttribute("selectedAccountId", accountId);
        return "operations/list";
    }

    @PostMapping("/{id}/break-transfer")
    public String breakTransfer(@PathVariable Long id, Authentication auth) {
        Long userId = currentUserService.requireUserId(auth);
        // TODO: break transfer logic via TransferMatcher
        return "redirect:/operations";
    }
}
