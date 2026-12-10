package com.akhana.akhana_admin.dto;

import com.akhana.akhana_admin.model.CustomerReturn;
import com.akhana.akhana_admin.model.PurchasePaymentRecordStatus;
import com.akhana.akhana_admin.model.SaleUnit;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** INV-13: a customer return of the cash session. */
public record CustomerReturnResponse(
    UUID id,
    String returnNumber,
    UUID cashSessionId,
    LocalDate operationDate,
    UUID productId,
    String productName,
    String productCode,
    SaleUnit saleUnit,
    BigDecimal quantity,
    BigDecimal amount,
    boolean restock,
    String comment,
    PurchasePaymentRecordStatus status,
    String createdBy,
    Instant createdAt,
    String voidedBy,
    Instant voidedAt,
    String voidReason
) {
    public static CustomerReturnResponse fromEntity(CustomerReturn ret) {
        return new CustomerReturnResponse(ret.getId(), ret.getReturnNumber(), ret.getCashSessionId(), ret.getOperationDate(),
            ret.getProduct().getId(), ret.getProductName(), ret.getProductCode(), ret.getProduct().getSaleUnit(),
            ret.getQuantity(), ret.getAmount(), Boolean.TRUE.equals(ret.getRestock()), ret.getComment(), ret.getStatus(),
            ret.getCreatedBy(), ret.getCreatedAt(), ret.getVoidedBy(), ret.getVoidedAt(), ret.getVoidReason());
    }
}
