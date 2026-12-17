package org.example.personalfinance.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * DTO для REST API (плоские представления сущностей без ленивых связей).
 */
public final class ApiDtos {

    private ApiDtos() {}

    @Schema(description = "Счёт пользователя")
    public record AccountDto(
            @Schema(description = "Идентификатор") Long id,
            @Schema(description = "Название") String name,
            @Schema(description = "Тип (BANK, CASH, SAVINGS)") String type,
            @Schema(description = "Баланс") BigDecimal balance,
            @Schema(description = "Дата создания") LocalDateTime createdAt) {}

    @Schema(description = "Категория пользователя")
    public record CategoryDto(
            @Schema(description = "Идентификатор") Long id,
            @Schema(description = "Название") String name,
            @Schema(description = "Дата создания") LocalDateTime createdAt) {}

    @Schema(description = "Операция по счёту")
    public record OperationDto(
            @Schema(description = "Идентификатор") Long id,
            @Schema(description = "Дата операции") LocalDate operationDate,
            @Schema(description = "Сумма") BigDecimal amount,
            @Schema(description = "Описание") String description,
            @Schema(description = "Тип (INCOME, EXPENSE, TRANSFER)") String type,
            @Schema(description = "Название счёта") String accountName,
            @Schema(description = "Название категории") String categoryName) {}

    @Schema(description = "Изменение категории/описания операции")
    public record OperationUpdateDto(
            @Schema(description = "Идентификатор категории (null — очистить)") Long categoryId,
            @Schema(description = "Описание") String description) {}

    @Schema(description = "Бюджет по категории на месяц")
    public record BudgetDto(
            @Schema(description = "Идентификатор") Long id,
            @Schema(description = "Категория") String categoryName,
            @Schema(description = "Лимит") BigDecimal limitAmount,
            @Schema(description = "Израсходовано") BigDecimal spent,
            @Schema(description = "Остаток") BigDecimal remaining,
            @Schema(description = "Процент исполнения") int percent) {}
}
