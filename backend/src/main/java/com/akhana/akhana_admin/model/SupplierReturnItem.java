package com.akhana.akhana_admin.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.UUID;

/** INV-16: what left of one purchase line, in base units, and what that part cost (its share of the line's subtotal). */
@Entity
@Table(name = "supplier_return_items")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SupplierReturnItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supplier_return_id", nullable = false, updatable = false)
    private SupplierReturn supplierReturn;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "purchase_item_id", nullable = false, updatable = false)
    private PurchaseItem purchaseItem;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "product_name", nullable = false, length = 150, updatable = false)
    private String productName;

    @Column(name = "product_code", length = 50, updatable = false)
    private String productCode;

    @Column(name = "base_quantity", nullable = false, precision = 12, scale = 3, updatable = false)
    private BigDecimal baseQuantity;

    @Column(nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal amount;
}
