package com.akhana.akhana_admin.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * INV-19: the pending purchase armed from Para pedir: the supplier and, for each product, its package (null: by unit
 * or kilo) and how many. The costs are the system's. clientRequestId keeps a retry from duplicating it (COM-27).
 */
public record ReorderPurchaseRequest(
    @NotNull(message = "El proveedor es obligatorio.")
    UUID supplierId,

    UUID clientRequestId,

    @NotEmpty(message = "Elige al menos un producto para pedir.")
    List<@Valid Line> lines
) {
    public record Line(
        @NotNull(message = "El producto es obligatorio.")
        UUID productId,

        UUID presentationId,

        @NotNull(message = "La cantidad es obligatoria.")
        BigDecimal quantity
    ) {
    }
}
