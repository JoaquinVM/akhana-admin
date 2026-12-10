package com.akhana.akhana_admin.dto;

import java.math.BigDecimal;

/**
 * INV-20: the inventory alerts of the dashboard: products under their minimum (as in Para pedir), with negative
 * stock to review, without sales or consumptions in 90 days (and their value at cost), and the products to count today
 * with those still pending (as in Conteo).
 */
public record InventoryAlertsResponse(
    int belowMinimum,
    int negativeStock,
    int withoutMovement,
    BigDecimal withoutMovementValue,
    int countsToday,
    int countsPending
) {
}
