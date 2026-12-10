package com.akhana.akhana_admin.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** INV-04, INV-19: the parameters of the minimum and of Para pedir, in whole days. */
public record InventorySettingsRequest(
    @NotNull(message = "Los días de venta son obligatorios.")
    @Min(value = 7, message = "Los días de venta deben estar entre 7 y 365.")
    @Max(value = 365, message = "Los días de venta deben estar entre 7 y 365.")
    Integer salesWindowDays,

    @NotNull(message = "Los días de colchón son obligatorios.")
    @Min(value = 0, message = "Los días de colchón deben estar entre 0 y 90.")
    @Max(value = 90, message = "Los días de colchón deben estar entre 0 y 90.")
    Integer safetyDays,

    @NotNull(message = "Los días de entrega por defecto son obligatorios.")
    @Min(value = 0, message = "Los días de entrega por defecto deben estar entre 0 y 90.")
    @Max(value = 90, message = "Los días de entrega por defecto deben estar entre 0 y 90.")
    Integer defaultLeadDays,

    @NotNull(message = "Los días que cubre el pedido son obligatorios.")
    @Min(value = 0, message = "Los días que cubre el pedido deben estar entre 0 y 180.")
    @Max(value = 180, message = "Los días que cubre el pedido deben estar entre 0 y 180.")
    Integer orderCoverDays
) {
}
