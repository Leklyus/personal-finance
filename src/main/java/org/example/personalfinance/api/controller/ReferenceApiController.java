package org.example.personalfinance.api.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.personalfinance.account.service.AccountService;
import org.example.personalfinance.api.dto.ApiDtos.AccountDto;
import org.example.personalfinance.category.service.CategoryService;
import org.example.personalfinance.api.dto.ApiDtos.CategoryDto;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST API справочников: счета и категории текущего пользователя (только чтение).
 */
@Tag(name = "Справочники", description = "Счета и категории текущего пользователя")
@RestController
@RequestMapping("/api")
public class ReferenceApiController {

    private final AccountService accountService;
    private final CategoryService categoryService;
    private final CurrentUserService currentUserService;

    public ReferenceApiController(AccountService accountService,
                                  CategoryService categoryService,
                                  CurrentUserService currentUserService) {
        this.accountService = accountService;
        this.categoryService = categoryService;
        this.currentUserService = currentUserService;
    }

    @Operation(summary = "Список счетов", description = "Все счета текущего пользователя.")
    @GetMapping("/accounts")
    public List<AccountDto> accounts(Authentication auth) {
        Long userId = currentUserService.requireUserId(auth);
        return accountService.findWithBalanceByUserId(userId).stream()
                .map(a -> new AccountDto(a.getId(), a.getName(), a.getType(),
                        a.getBalance(), a.getCreatedAt()))
                .toList();
    }

    @Operation(summary = "Список категорий", description = "Все категории текущего пользователя.")
    @GetMapping("/categories")
    public List<CategoryDto> categories(Authentication auth) {
        Long userId = currentUserService.requireUserId(auth);
        return categoryService.findByUserId(userId).stream()
                .map(c -> new CategoryDto(c.getId(), c.getName(), c.getCreatedAt()))
                .toList();
    }
}
