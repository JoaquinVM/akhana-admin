package com.akhana.akhana_admin.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "purchase_payments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PurchasePayment {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // FIN-11: import of the historical migration that created it; null for records of the system
    @Column(name = "historical_import_id", updatable = false)
    private UUID historicalImportId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_id", nullable = false)
    private Purchase purchase;

    // Exactly one source: an account or a person who paid for the business (DEU-02)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_id")
    private FinancialAccount account;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "creditor_id")
    private Creditor creditor;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "payment_date", nullable = false)
    private Instant paymentDate;

    // CAJ-11: store day it counts for (the day of its movement, or the day it was recorded when a person paid)
    @Column(name = "operation_date", nullable = false, updatable = false)
    private LocalDate operationDate;

    // The Pedido expense this payment generated (COM-06); null when a person paid (DEU-02)
    // INV-16: paid with the credit a return left with the supplier; it moves no money (no account, no person)
    @Column(name = "supplier_credit", nullable = false, updatable = false)
    @Builder.Default
    private Boolean supplierCredit = false;

    @Column(name = "financial_transaction_id")
    private UUID financialTransactionId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PurchasePaymentRecordStatus status = PurchasePaymentRecordStatus.ACTIVO;

    @Column(name = "created_by", nullable = false, length = 100, updatable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "voided_by", length = 100)
    private String voidedBy;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "void_reason", length = 500)
    private String voidReason;

    /** FIN-11: imported from the spreadsheets; it cannot be voided or edited. */
    public boolean isHistorical() {
        return historicalImportId != null;
    }
}
