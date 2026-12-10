package com.akhana.akhana_admin.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** INV-16: the credit returns left with a supplier, which its next purchase takes. */
public record SupplierCreditResponse(UUID supplierId, BigDecimal credit) {
}
