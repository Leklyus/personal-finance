package org.example.personalfinance.api.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.example.personalfinance.api.dto.ApiDtos.OperationDto;
import org.example.personalfinance.operation.service.OperationService;
import org.example.personalfinance.security.CurrentUserService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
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
                .map(op -> new OperationDto(
                        op.getId(),
                        op.getOperationDate(),
                        op.getAmount(),
                        op.getDescription(),
                        op.getType(),
                        op.getAccount() != null ? op.getAccount().getName() : null,
                        op.getCategory() != null ? op.getCategory().getName() : null))
                .toList();
    }
}
