package com.akhana.akhana_admin.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "financial_transactions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FinancialTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // FIN-11: import of the historical migration that created it; null for records of the system
    @Column(name = "historical_import_id", updatable = false)
    private UUID historicalImportId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private FinancialTransactionType type;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_account_id", nullable = false)
    private FinancialAccount sourceAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "destination_account_id")
    private FinancialAccount destinationAccount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private FinancialCategory category;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "transaction_date", nullable = false)
    private Instant transactionDate;

    // CAJ-11: store day it counts for (its session's or sale's day, else the day it was recorded)
    @Column(name = "operation_date", nullable = false, updatable = false)
    private LocalDate operationDate;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(length = 500)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private FinancialTransactionStatus status = FinancialTransactionStatus.ACTIVO;

    @Column(name = "sale_id")
    private UUID saleId;

    @Column(name = "cash_session_id")
    private UUID cashSessionId;

    // Payment or shipping of a purchase (COM-06, P-24): managed only from Compras
    @Column(name = "purchase_id", updatable = false)
    private UUID purchaseId;

    // Repayment to a person (DEU-03): managed only from Deudas
    @Column(name = "creditor_repayment_id", updatable = false)
    private UUID creditorRepaymentId;

    // Collection from a customer (DEU-06): managed only from Deudas
    @Column(name = "customer_collection_id", updatable = false)
    private UUID customerCollectionId;

    // Money of a customer return (INV-13): managed only from the POS
    @Column(name = "customer_return_id", updatable = false)
    private UUID customerReturnId;

    // Money a supplier gave back for a return (INV-16): managed only from Compras
    @Column(name = "supplier_return_id", updatable = false)
    private UUID supplierReturnId;

    // Creation audit (apart from transactionDate)
    @Column(name = "created_by", nullable = false, length = 100, updatable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // Update audit
    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    // Void audit
    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "voided_by", length = 100)
    private String voidedBy;

    @Column(name = "void_reason", length = 500)
    private String voidReason;

    @PrePersist
    public void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (transactionDate == null) {
            transactionDate = Instant.now();
        }
        if (status == null) {
            status = FinancialTransactionStatus.ACTIVO;
        }
    }

    /** FIN-11: imported from the spreadsheets; it cannot be voided or edited. */
    public boolean isHistorical() {
        return historicalImportId != null;
    }
}
