package com.akhana.akhana_admin.dto;

import com.akhana.akhana_admin.model.Creditor;
import com.akhana.akhana_admin.model.DeliveryStatus;
import com.akhana.akhana_admin.model.DeliveryType;
import com.akhana.akhana_admin.model.FinancialAccount;
import com.akhana.akhana_admin.model.Purchase;
import com.akhana.akhana_admin.model.PurchasePaymentStatus;
import com.akhana.akhana_admin.model.PurchaseStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Purchase with its derived payment status and balance (COM-04). The list leaves items and payments empty;
 * the detail fills them.
 */
public record PurchaseResponse(
    UUID id,
    String purchaseNumber,
    UUID supplierId,
    String supplierName,
    LocalDate purchaseDate,
    PurchaseStatus status,
    BigDecimal itemsTotal,
    BigDecimal shippingCost,
    BigDecimal totalAmount,
    BigDecimal paidAmount,
    BigDecimal balance,
    PurchasePaymentStatus paymentStatus,
    boolean consignment,
    String comment,
    UUID shippingAccountId,
    String shippingAccountName,
    // DEU-02: the person who paid the shipping, instead of an account; only in the detail
    UUID shippingCreditorId,
    String shippingCreditorName,
    DeliveryType deliveryType,
    DeliveryStatus deliveryStatus,
    LocalDate deliveryDate,
    String createdBy,
    Instant createdAt,
    String updatedBy,
    Instant updatedAt,
    String voidedBy,
    Instant voidedAt,
    String voidReason,
    List<PurchaseItemResponse> items,
    List<PurchasePaymentResponse> payments,
    // COM-12: edits, the most recent first
    List<PurchaseRevisionResponse> revisions,
    // FIN-11: migrated from the spreadsheet; it only accepts new payments
    boolean historical,
    // COM-22: its costs are the system's until the real ones are registered, and its amount is an estimate
    boolean costToConfirm,
    // COM-23: the active invoice photo; only in the detail
    UUID photoId,
    // INV-16: what the returns to the supplier took off what is owed, and the returns (only in the detail)
    BigDecimal returnedAmount,
    List<SupplierReturnResponse> returns
) {
    public static PurchaseResponse summary(Purchase purchase) {
        return of(purchase, null, null, List.of(), List.of(), List.of(), null, List.of());
    }

    /** The shipping was paid by an account or a person (DEU-02), or neither when it is 0. */
    public static PurchaseResponse detail(Purchase purchase, FinancialAccount shippingAccount, Creditor shippingCreditor,
                                          UUID photoId) {
        return of(
            purchase,
            shippingAccount,
            shippingCreditor,
            // Lines removed while editing are only in the revisions (COM-11)
            purchase.getItems().stream().filter(item -> !item.isRemoved())
                .map(item -> PurchaseItemResponse.fromEntity(item, returnedOf(purchase, item))).toList(),
            purchase.getPayments().stream().map(PurchasePaymentResponse::fromEntity).toList(),
            purchase.getRevisions().stream().map(PurchaseRevisionResponse::fromEntity).toList(),
            photoId,
            purchase.getSupplierReturns().stream().map(SupplierReturnResponse::fromEntity).toList()
        );
    }

    /** INV-16: base units of the line that active returns took back to the supplier. */
    public static BigDecimal returnedOf(Purchase purchase, com.akhana.akhana_admin.model.PurchaseItem line) {
        return purchase.getSupplierReturns().stream()
            .filter(com.akhana.akhana_admin.model.SupplierReturn::isActive)
            .flatMap(r -> r.getItems().stream())
            .filter(i -> i.getPurchaseItem().getId().equals(line.getId()))
            .map(com.akhana.akhana_admin.model.SupplierReturnItem::getBaseQuantity)
            .reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add);
    }

    private static PurchaseResponse of(Purchase purchase, FinancialAccount shippingAccount, Creditor shippingCreditor,
                                       List<PurchaseItemResponse> items, List<PurchasePaymentResponse> payments,
                                       List<PurchaseRevisionResponse> revisions, UUID photoId,
                                       List<SupplierReturnResponse> returns) {
        return new PurchaseResponse(
            purchase.getId(),
            purchase.getPurchaseNumber(),
            purchase.getSupplier().getId(),
            purchase.getSupplier().getName(),
            purchase.getPurchaseDate(),
            purchase.getStatus(),
            purchase.getItemsTotal(),
            purchase.getShippingCost(),
            purchase.getTotalAmount(),
            purchase.getPaidAmount(),
            purchase.getBalance(),
            purchase.getPaymentStatus(),
            Boolean.TRUE.equals(purchase.getConsignment()),
            purchase.getComment(),
            shippingAccount != null ? shippingAccount.getId() : null,
            shippingAccount != null ? shippingAccount.getName() : null,
            shippingCreditor != null ? shippingCreditor.getId() : null,
            shippingCreditor != null ? shippingCreditor.getName() : null,
            purchase.getDeliveryType(),
            purchase.getDeliveryStatus(),
            purchase.getDeliveryDate(),
            purchase.getCreatedBy(),
            purchase.getCreatedAt(),
            purchase.getUpdatedBy(),
            purchase.getUpdatedAt(),
            purchase.getVoidedBy(),
            purchase.getVoidedAt(),
            purchase.getVoidReason(),
            items,
            payments,
            revisions,
            purchase.isHistorical(),
            Boolean.TRUE.equals(purchase.getCostToConfirm()),
            photoId,
            purchase.getReturnedAmount(),
            returns
        );
    }
}
