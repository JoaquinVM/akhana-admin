package com.akhana.akhana_admin.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * INV-13: a customer return at the POS, with the cash session open and without looking for the sale (P-09). Its money
 * leaves Caja as «Devolución»; the product goes back to sale at the average of the moment, or is waste. Voided with a
 * reason while its session is open, never deleted (RG-01, RG-03).
 */
@Entity
@Table(name = "customer_returns")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CustomerReturn {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "return_number", nullable = false, length = 20, updatable = false)
    private String returnNumber;

    // The id the screen made for this return, repeated on its retries
    @Column(name = "client_request_id", updatable = false)
    private UUID clientRequestId;

    @Column(name = "cash_session_id", nullable = false, updatable = false)
    private UUID cashSessionId;

    // CAJ-11: the day of its session, the one it subtracts from in «Ventas por día»
    @Column(name = "operation_date", nullable = false, updatable = false)
    private LocalDate operationDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "product_name", nullable = false, length = 150, updatable = false)
    private String productName;

    @Column(name = "product_code", length = 50, updatable = false)
    private String productCode;

    // In the product's base unit: units, or kilos with 3 decimals (CAT-14)
    @Column(nullable = false, precision = 12, scale = 3, updatable = false)
    private BigDecimal quantity;

    @Column(nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal amount;

    // True: back to sale; false: waste
    @Column(nullable = false, updatable = false)
    private Boolean restock;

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

    public boolean isActive() {
        return status == PurchasePaymentRecordStatus.ACTIVO;
    }
}
