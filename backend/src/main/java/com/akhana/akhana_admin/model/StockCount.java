package com.akhana.akhana_admin.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** INV-05: a count of a category (or of loose products, without one), blind until it is reviewed. */
@Entity
@Table(name = "stock_counts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockCount {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "count_number", nullable = false, updatable = false)
    private Long countNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", updatable = false)
    private Category category;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private StockCountStatus status = StockCountStatus.ABIERTO;

    @OneToMany(mappedBy = "stockCount", cascade = CascadeType.ALL)
    @OrderBy("countedAt ASC")
    @Builder.Default
    private List<StockCountLine> lines = new ArrayList<>();

    @Column(name = "created_by", nullable = false, length = 100, updatable = false)
    private String createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "closed_by", length = 100)
    private String closedBy;

    @Column(name = "closed_at")
    private Instant closedAt;

    // INV-17: a cyclic count lists the products the day proposed, kept as they were when it started
    @Column(nullable = false, updatable = false)
    @Builder.Default
    private boolean cyclic = false;

    @ElementCollection
    @CollectionTable(name = "stock_count_planned_products", joinColumns = @JoinColumn(name = "stock_count_id"))
    @Column(name = "product_id", nullable = false)
    @Builder.Default
    private Set<UUID> plannedProductIds = new HashSet<>();
}
