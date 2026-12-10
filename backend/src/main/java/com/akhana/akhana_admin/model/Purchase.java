package com.akhana.akhana_admin.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "purchases")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Purchase {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // FIN-11: import of the historical migration that created it; null for records of the system
    @Column(name = "historical_import_id", updatable = false)
    private UUID historicalImportId;

    // COM-27: id the form made for this new purchase; a retry with it gets this purchase back. Null for old ones
    @Column(name = "client_request_id", updatable = false)
    private UUID clientRequestId;

    @Column(name = "purchase_number", nullable = false, length = 50, updatable = false)
    private String purchaseNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_id", nullable = false)
    private Supplier supplier;

    @Column(name = "purchase_date", nullable = false)
    private LocalDate purchaseDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PurchaseStatus status = PurchaseStatus.REGISTRADO;

    // Sum of the lines: what is owed to the supplier (COM-04)
    @Column(name = "items_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal itemsTotal;

    // Paid apart as a Transporte expense (P-24)
    @Column(name = "shipping_cost", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal shippingCost = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    // Sum of active payments, kept under the purchase lock
    @Column(name = "paid_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(nullable = false)
    @Builder.Default
    private Boolean consignment = false;

    @Column(length = 500)
    private String comment;

    // COM-22: from a text, its costs are the system's until the real ones are registered; the amount is an estimate
    @Column(name = "cost_to_confirm", nullable = false)
    @Builder.Default
    private Boolean costToConfirm = false;

    // COM-07: while pending the date is the expected one; once delivered, the delivery date
    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_type", nullable = false, length = 20)
    @Builder.Default
    private DeliveryType deliveryType = DeliveryType.EN_TIENDA;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_status", nullable = false, length = 20)
    @Builder.Default
    private DeliveryStatus deliveryStatus = DeliveryStatus.PENDIENTE;

    @Column(name = "delivery_date")
    private LocalDate deliveryDate;

    @Column(name = "created_by", nullable = false, length = 100, updatable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "voided_by", length = 100)
    private String voidedBy;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "void_reason", length = 500)
    private String voidReason;

    @OneToMany(mappedBy = "purchase", cascade = CascadeType.ALL)
    @OrderBy("id")
    @Builder.Default
    private List<PurchaseItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "purchase", cascade = CascadeType.ALL)
    @OrderBy("operationDate, paymentDate")
    @Builder.Default
    private List<PurchasePayment> payments = new ArrayList<>();

    // COM-12: edits with who, when, why and what changed, the most recent first
    @OneToMany(mappedBy = "purchase", cascade = CascadeType.ALL)
    @OrderBy("revisedAt DESC")
    @Builder.Default
    private List<PurchaseRevision> revisions = new ArrayList<>();

    // INV-16: what the returns to the supplier took off what is owed for the purchase
    @Column(name = "returned_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal returnedAmount = BigDecimal.ZERO.setScale(2);

    // INV-16: its returns to the supplier, oldest first
    @OneToMany(mappedBy = "purchase")
    @OrderBy("createdAt")
    @Builder.Default
    private List<SupplierReturn> supplierReturns = new ArrayList<>();

    /** COM-04 with INV-16: what is owed for the lines once the returns to the supplier are taken off. */
    public BigDecimal getOwedAmount() {
        return itemsTotal.subtract(returnedAmount != null ? returnedAmount : BigDecimal.ZERO);
    }

    public BigDecimal getBalance() {
        BigDecimal balance = getOwedAmount().subtract(paidAmount);
        return balance.signum() > 0 ? balance : BigDecimal.ZERO.setScale(2);
    }

    /** INV-16: it has returns to the supplier that were not voided. */
    public boolean hasActiveReturns() {
        return supplierReturns.stream().anyMatch(SupplierReturn::isActive);
    }

    public PurchasePaymentStatus getPaymentStatus() {
        if (paidAmount.compareTo(getOwedAmount()) >= 0) {
            return PurchasePaymentStatus.PAGADO;
        }
        if (paidAmount.signum() > 0) {
            return PurchasePaymentStatus.A_CUENTA;
        }
        return Boolean.TRUE.equals(consignment) ? PurchasePaymentStatus.CONSIGNACION : PurchasePaymentStatus.POR_PAGAR;
    }

    /** FIN-11: imported from the spreadsheets; it cannot be voided or edited. */
    public boolean isHistorical() {
        return historicalImportId != null;
    }

    // INV-18: when it was marked delivered; null while pending and for the ones delivered before the V2
    @Column(name = "delivered_at")
    private Instant deliveredAt;
}
