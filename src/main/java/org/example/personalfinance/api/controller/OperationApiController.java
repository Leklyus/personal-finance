package org.example.personalfinance.api.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.personalfinance.api.dto.ApiDtos.OperationDto;
import org.example.personalfinance.api.dto.ApiDtos.OperationUpdateDto;
import org.example.personalfinance.operation.service.OperationService;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * REST API операций текущего пользователя (только чтение).
 */
@Tag(name = "Операции", description = "Операции по счетам текущего пользователя")
@RestController
@RequestMapping("/api/operations")
public class OperationApiController {

    private final OperationService operationService;
    private final CurrentUserService currentUserService;

    public OperationApiController(OperationService operationService,
                                  CurrentUserService currentUserService) {
        this.operationService = operationService;
        this.currentUserService = currentUserService;
    }

    @Operation(summary = "Список операций",
            description = "Операции текущего пользователя. Можно отфильтровать по счёту (accountId).")
    @GetMapping
    public List<OperationDto> operations(@RequestParam(required = false) Long accountId,
                                         Authentication auth) {
        Long userId = currentUserService.requireUserId(auth);
        return operationService.findByUserIdAndAccount(userId, accountId).stream()
                .map(this::toDto)
                .toList();
    }

    @Operation(summary = "Изменить категорию/описание операции",
            description = "Ручное назначение категории (разметка после импорта). Сумма/дата/счёт недоступны.")
    @PutMapping("/{id}")
    public OperationDto updateOperation(@PathVariable Long id,
                                        @RequestBody OperationUpdateDto request,
                                        Authentication auth) {
        Long userId = currentUserService.requireUserId(auth);
        org.example.personalfinance.operation.entity.Operation updated =
                operationService.updateCategoryAndDescription(
                        id, userId, request.categoryId(), request.description());
        return toDto(updated);
    }

    private OperationDto toDto(org.example.personalfinance.operation.entity.Operation op) {
        return new OperationDto(
                op.getId(),
                op.getOperationDate(),
                op.getAmount(),
                op.getDescription(),
                op.getType(),
                op.getAccount() != null ? op.getAccount().getName() : null,
                op.getCategory() != null ? op.getCategory().getName() : null);
    }
}
