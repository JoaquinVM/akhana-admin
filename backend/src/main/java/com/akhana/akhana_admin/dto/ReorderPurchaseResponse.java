package com.akhana.akhana_admin.dto;

import java.util.UUID;

/**
 * INV-19: the pending purchase that was registered and the message for the supplier; whatsappUrl opens WhatsApp with
 * it, null when the supplier has no phone that works (the message is copied).
 */
public record ReorderPurchaseResponse(
    UUID purchaseId,
    String purchaseNumber,
    String supplierName,
    String message,
    String whatsappUrl
) {
}
