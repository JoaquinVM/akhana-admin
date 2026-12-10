package com.akhana.akhana_admin.service;

import com.akhana.akhana_admin.dto.InventorySettingsRequest;
import com.akhana.akhana_admin.dto.InventorySettingsResponse;
import com.akhana.akhana_admin.dto.ReorderPurchaseRequest;
import com.akhana.akhana_admin.dto.ReorderPurchaseResponse;
import com.akhana.akhana_admin.dto.ReorderResponse;
import com.akhana.akhana_admin.dto.StockMinimumRequest;
import com.akhana.akhana_admin.dto.StockMinimumResponse;

import java.util.UUID;

/** INV-04, INV-19: the minimum of each product, its parameters and Para pedir. */
public interface ReplenishmentService {

    InventorySettingsResponse getSettings();

    InventorySettingsResponse updateSettings(InventorySettingsRequest request, String username);

    /** INV-04: fixes the minimum by hand, or goes back to the suggested one with a null minimum. */
    StockMinimumResponse setMinimum(UUID productId, StockMinimumRequest request, String username);

    /** INV-19: the products under their minimum, counting what is on its way, by supplier. */
    ReorderResponse getReorder();

    /** INV-20: how many products Para pedir lists. */
    int countBelowMinimum();

    /** INV-19: registers the pending purchase armed from Para pedir and the message for the supplier. */
    ReorderPurchaseResponse orderFromSupplier(ReorderPurchaseRequest request, String username);
}
