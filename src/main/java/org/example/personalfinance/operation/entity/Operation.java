package org.example.personalfinance.operation.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "operations")
public class Operation {

    public enum Type {
        INCOME, EXPENSE, TRANSFER
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id", nullable = false)
    private org.example.personalfinance.account.entity.Account account;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private org.example.personalfinance.category.entity.Category category;

    @Column(name = "operation_date", nullable = false)
    private LocalDate operationDate;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(nullable = false, length = 1024)
    private String description;

    @Column(nullable = false, length = 16)
    private String type;

    @Column(name = "transfer_group_id", columnDefinition = "UUID")
    private UUID transferGroupId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "import_batch_id", nullable = false)
    private org.example.personalfinance.importcsv.entity.ImportBatch importBatch;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }

    public org.example.personalfinance.account.entity.Account getAccount() { return account; }
    public void setAccount(org.example.personalfinance.account.entity.Account account) { this.account = account; }

    public org.example.personalfinance.category.entity.Category getCategory() { return category; }
    public void setCategory(org.example.personalfinance.category.entity.Category category) { this.category = category; }

    public LocalDate getOperationDate() { return operationDate; }
    public void setOperationDate(LocalDate operationDate) { this.operationDate = operationDate; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public UUID getTransferGroupId() { return transferGroupId; }
    public void setTransferGroupId(UUID transferGroupId) { this.transferGroupId = transferGroupId; }

    public org.example.personalfinance.importcsv.entity.ImportBatch getImportBatch() { return importBatch; }
    public void setImportBatch(org.example.personalfinance.importcsv.entity.ImportBatch importBatch) { this.importBatch = importBatch; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
