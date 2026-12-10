package com.akhana.akhana_admin.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * INV-04, INV-19: the parameters of the suggested minimum and of Para pedir, a single row (id 1) changed on screen,
 * with who and when.
 */
@Entity
@Table(name = "inventory_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventorySettings {

    public static final short SINGLE_ROW = 1;

    @Id
    private Short id;

    /** Days of sales the daily sale is taken from (60). */
    @Column(name = "sales_window_days", nullable = false)
    private int salesWindowDays;

    /** Days of sales kept as a cushion on top of what sells while the order arrives (7). */
    @Column(name = "safety_days", nullable = false)
    private int safetyDays;

    /** Days a supplier takes when it has no delivered purchase to measure it with (7). */
    @Column(name = "default_lead_days", nullable = false)
    private int defaultLeadDays;

    /** Days of sales an order covers beyond the minimum (14, decision D1). */
    @Column(name = "order_cover_days", nullable = false)
    private int orderCoverDays;

    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
