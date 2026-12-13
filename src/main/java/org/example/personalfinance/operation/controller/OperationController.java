package org.example.personalfinance.operation.controller;

import org.example.personalfinance.operation.service.OperationService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/operations")
public class OperationController {

    private final OperationService operationService;

    public OperationController(OperationService operationService) {
        this.operationService = operationService;
    }

    @GetMapping
    public String list(@RequestParam(required = false) Long accountId,
                       @RequestParam(required = false) String month,
                       Authentication auth,
                       Model model) {
        Long userId = getCurrentUserId(auth);
        model.addAttribute("operations", operationService.findByUserIdAndAccount(userId, accountId));
        return "operations/list";
    }

    @PostMapping("/{id}/break-transfer")
    public String breakTransfer(@PathVariable Long id, Authentication auth) {
        Long userId = getCurrentUserId(auth);
        // TODO: break transfer logic via TransferMatcher
        return "redirect:/operations";
    }

    private Long getCurrentUserId(Authentication auth) {
        // TODO: resolve userId from SecurityContext
        return 1L;
    }
}
