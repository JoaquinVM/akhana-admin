package com.akhana.akhana_admin.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * INV-13: a customer return at the POS: the product, how much of it (in its base unit) and the money given back from
 * Caja, without looking for the sale. {@code restock} says whether the product goes back to sale or is waste.
 */
public record CustomerReturnRequest(
    UUID clientRequestId,

    @NotNull(message = "Elige el producto que se devuelve.")
    UUID productId,

    @NotNull(message = "Escribe la cantidad que se devuelve.")
    BigDecimal quantity,

    @NotNull(message = "Escribe el monto que se devuelve.")
    BigDecimal amount,

    @NotNull(message = "Elige si el producto vuelve a la venta o es merma.")
    Boolean restock,

    @Size(max = 500, message = "El comentario no puede exceder 500 caracteres.")
    String comment
) {
}
