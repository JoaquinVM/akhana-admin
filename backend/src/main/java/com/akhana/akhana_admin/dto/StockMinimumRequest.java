package com.akhana.akhana_admin.dto;

import java.math.BigDecimal;

/** INV-04: the minimum fixed by hand, in the base unit; null goes back to the suggested one. */
public record StockMinimumRequest(BigDecimal minimum) {
}
