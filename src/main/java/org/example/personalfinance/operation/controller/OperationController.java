package org.example.personalfinance.operation.controller;

import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.category.service.CategoryService;
import org.example.personalfinance.operation.service.OperationService;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/operations")
public class OperationController {

    private final OperationService operationService;
    private final AccountService accountService;
    private final CategoryService categoryService;
    private final CurrentUserService currentUserService;

    public OperationController(OperationService operationService,
                               AccountService accountService,
                               CategoryService categoryService,
                               CurrentUserService currentUserService) {
        this.operationService = operationService;
        this.accountService = accountService;
        this.categoryService = categoryService;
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
        model.addAttribute("categories", categoryService.findByUserId(userId));
        model.addAttribute("selectedAccountId", accountId);
        return "operations/list";
    }

    /**
     * Ручное назначение категории и описания операции (разметка после импорта).
     */
    @PostMapping("/{id}")
    public String updateOperation(@PathVariable Long id,
                                  @RequestParam(required = false) Long categoryId,
                                  @RequestParam(required = false) String description,
                                  Authentication auth,
                                  RedirectAttributes redirectAttributes) {
        Long userId = currentUserService.requireUserId(auth);
        try {
            operationService.updateCategoryAndDescription(id, userId, categoryId, description);
            redirectAttributes.addFlashAttribute("message", "Операция обновлена");
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/operations";
    }

    @PostMapping("/{id}/break-transfer")
    public String breakTransfer(@PathVariable Long id, Authentication auth) {
        Long userId = currentUserService.requireUserId(auth);
        // TODO: break transfer logic via TransferMatcher
        return "redirect:/operations";
    }
}
