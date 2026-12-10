package com.akhana.akhana_admin.dto;

import com.akhana.akhana_admin.model.FinancialAccount;
import com.akhana.akhana_admin.model.PurchasePaymentRecordStatus;
import com.akhana.akhana_admin.model.SaleUnit;
import com.akhana.akhana_admin.model.SupplierReturn;
import com.akhana.akhana_admin.model.SupplierReturnItem;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** INV-16: a return to the supplier, with how its amount was settled. */
public record SupplierReturnResponse(
    UUID id,
    String returnNumber,
    BigDecimal amount,
    BigDecimal balanceAmount,
    BigDecimal creditAmount,
    BigDecimal refundAmount,
    UUID refundAccountId,
    String refundAccountName,
    String comment,
    PurchasePaymentRecordStatus status,
    String createdBy,
    Instant createdAt,
    String voidedBy,
    Instant voidedAt,
    String voidReason,
    List<Item> items
) {
    public record Item(UUID purchaseItemId, UUID productId, String productName, String productCode, SaleUnit saleUnit,
                       BigDecimal baseQuantity, BigDecimal amount) {
        static Item fromEntity(SupplierReturnItem item) {
            return new Item(item.getPurchaseItem().getId(), item.getProduct().getId(), item.getProductName(),
                item.getProductCode(), item.getProduct().getSaleUnit(), item.getBaseQuantity(), item.getAmount());
        }
    }

    public static SupplierReturnResponse fromEntity(SupplierReturn ret) {
        FinancialAccount account = ret.getRefundAccount();
        return new SupplierReturnResponse(ret.getId(), ret.getReturnNumber(), ret.getAmount(), ret.getBalanceAmount(),
            ret.getCreditAmount(), ret.getRefundAmount(), account != null ? account.getId() : null,
            account != null ? account.getName() : null, ret.getComment(), ret.getStatus(), ret.getCreatedBy(),
            ret.getCreatedAt(), ret.getVoidedBy(), ret.getVoidedAt(), ret.getVoidReason(),
            ret.getItems().stream().map(Item::fromEntity).toList());
    }
}
