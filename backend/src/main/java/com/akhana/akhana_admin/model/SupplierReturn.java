package com.akhana.akhana_admin.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * INV-16: what goes back to the supplier from a delivered purchase. Its amount (what that part of the lines cost,
 * without shipping) first lowers the purchase balance; what was already paid becomes a credit with the supplier, taken
 * by its next purchase, or money given back into an account. Voided with a reason, never deleted (RG-01, RG-03).
 */
@Entity
@Table(name = "supplier_returns")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupplierReturn {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "return_number", nullable = false, length = 20, updatable = false)
    private String returnNumber;

    // The id the screen made for this return, repeated on its retries
    @Column(name = "client_request_id", updatable = false)
    private UUID clientRequestId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_id", nullable = false, updatable = false)
    private Purchase purchase;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id", nullable = false, updatable = false)
    private Supplier supplier;

    @Column(nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal amount;

    // What lowered the balance of the purchase
    @Column(name = "balance_amount", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal balanceAmount;

    // What stays as a credit with the supplier
    @Column(name = "credit_amount", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal creditAmount;

    // What the supplier gave back in money, into refundAccount
    @Column(name = "refund_amount", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal refundAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "refund_account_id", updatable = false)
    private FinancialAccount refundAccount;

    @Column(length = 500, updatable = false)
    private String comment;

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

    @OneToMany(mappedBy = "supplierReturn", cascade = CascadeType.ALL)
    @OrderBy("id")
    @Builder.Default
    private List<SupplierReturnItem> items = new ArrayList<>();

    public boolean isActive() {
        return status == PurchasePaymentRecordStatus.ACTIVO;
    }
}
