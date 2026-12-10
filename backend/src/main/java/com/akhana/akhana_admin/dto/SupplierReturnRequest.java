package com.akhana.akhana_admin.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * INV-16: what goes back to the supplier from a delivered purchase, by line and in base units. When the amount is more
 * than the balance, {@code excess} says what happens to the rest: a credit with the supplier or money given back into
 * {@code refundAccountId}, an account that is not Caja.
 */
public record SupplierReturnRequest(
    UUID clientRequestId,

    @NotEmpty(message = "Elige qué se devuelve al proveedor.")
    List<@Valid Line> lines,

    Excess excess,

    UUID refundAccountId,

    @Size(max = 500, message = "El comentario no puede exceder 500 caracteres.")
    String comment
) {
    public enum Excess { CREDIT, REFUND }

    public record Line(
        @NotNull(message = "La línea es obligatoria.")
        UUID purchaseItemId,

        @NotNull(message = "La cantidad es obligatoria.")
        BigDecimal quantity
    ) {}
}
