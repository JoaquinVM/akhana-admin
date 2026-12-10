package com.akhana.akhana_admin.model;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * INV-04: a change of the minimum fixed by hand. Never edited: the last row of a product is in force, and a null
 * minimum goes back to the suggested one (RG-01, RG-02).
 */
@Entity
@Table(name = "product_minimum_changes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductMinimumChange {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Generated(event = EventType.INSERT)
    @Column(insertable = false, updatable = false)
    private Long seq;

    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;

    @Column(name = "minimum_quantity", precision = 14, scale = 3, updatable = false)
    private BigDecimal minimumQuantity;

    @Column(name = "changed_by", nullable = false, length = 100, updatable = false)
    private String changedBy;

    @Column(name = "changed_at", nullable = false, updatable = false)
    private Instant changedAt;
}
