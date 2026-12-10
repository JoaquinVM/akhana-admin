package com.akhana.akhana_admin.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * INV-04: the minimum of a product: the suggested one, the one fixed by hand (null: none), the one in force, and who
 * changed it by hand last and when (null: never).
 */
public record StockMinimumResponse(
    UUID productId,
    BigDecimal suggestedMinimum,
    BigDecimal manualMinimum,
    BigDecimal minimum,
    String changedBy,
    Instant changedAt
) {
}
