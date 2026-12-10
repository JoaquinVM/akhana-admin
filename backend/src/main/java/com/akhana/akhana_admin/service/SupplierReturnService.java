package com.akhana.akhana_admin.service;

import com.akhana.akhana_admin.dto.PurchaseResponse;
import com.akhana.akhana_admin.dto.SupplierCreditResponse;
import com.akhana.akhana_admin.dto.SupplierReturnRequest;
import com.akhana.akhana_admin.dto.VoidPurchaseRequest;

import java.util.UUID;

/** INV-16: returns to the supplier, tied to a delivered purchase, and the credit they leave with it. */
public interface SupplierReturnService {

    PurchaseResponse registerReturn(UUID purchaseId, SupplierReturnRequest request, String username);

    PurchaseResponse voidReturn(UUID purchaseId, UUID returnId, VoidPurchaseRequest request, String username);

    SupplierCreditResponse getCredit(UUID supplierId);
}
