package com.akhana.akhana_admin.dto;

import com.akhana.akhana_admin.model.InventorySettings;

import java.time.Instant;

/** INV-04, INV-19: the parameters of the minimum and of Para pedir, with who changed them last and when. */
public record InventorySettingsResponse(
    int salesWindowDays,
    int safetyDays,
    int defaultLeadDays,
    int orderCoverDays,
    String updatedBy,
    Instant updatedAt
) {
    public static InventorySettingsResponse from(InventorySettings settings) {
        return new InventorySettingsResponse(settings.getSalesWindowDays(), settings.getSafetyDays(),
            settings.getDefaultLeadDays(), settings.getOrderCoverDays(), settings.getUpdatedBy(), settings.getUpdatedAt());
    }
}
