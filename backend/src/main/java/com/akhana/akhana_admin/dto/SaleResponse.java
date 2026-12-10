package com.akhana.akhana_admin.dto;

import com.akhana.akhana_admin.model.PaymentMethod;
import com.akhana.akhana_admin.model.Sale;
import com.akhana.akhana_admin.model.SaleStatus;
import com.akhana.akhana_admin.model.SaleType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

public record SaleResponse(
    UUID id,
    String saleNumber,
    UUID cashSessionId,
    Long sessionNumber,
    SaleStatus status,
    BigDecimal subtotalAmount,
    BigDecimal discountItemsTotal,
    BigDecimal globalDiscountAmount,
    BigDecimal discountTotal,
    BigDecimal totalAmount,
    PaymentMethod paymentMethod,
    BigDecimal amountCash,
    BigDecimal amountQr,
    BigDecimal amountReceived,
    BigDecimal changeGiven,
    String description,
    String createdBy,
    Instant createdAt,
    Instant voidedAt,
    String voidedBy,
    String voidReason,
    List<SaleItemResponse> items,
    SaleType saleType,
    UUID customerId,
    String customerName,
    BigDecimal creditAmount,
    // FIN-11: migrated from the spreadsheet, without cash session or payments
    boolean historical,
    // CAJ-11: day it counts for (the day of its session); createdAt is the real time it was recorded
    LocalDate operationDate,
    // POS-04 (097): rounding of the cash paid to Bs 0.10, already inside totalAmount
    BigDecimal cashRounding,
    // INV-10 (D1): sold confirming «¿Vender igual?» with more than the recorded stock
    boolean negativeStockConfirmed
) {
    /** Without the INV-10 mark: a sale that never went below the recorded stock. */
    public SaleResponse(UUID id, String saleNumber, UUID cashSessionId, Long sessionNumber, SaleStatus status,
                        BigDecimal subtotalAmount, BigDecimal discountItemsTotal, BigDecimal globalDiscountAmount,
                        BigDecimal discountTotal, BigDecimal totalAmount, PaymentMethod paymentMethod,
                        BigDecimal amountCash, BigDecimal amountQr, BigDecimal amountReceived, BigDecimal changeGiven,
                        String description, String createdBy, Instant createdAt, Instant voidedAt, String voidedBy,
                        String voidReason, List<SaleItemResponse> items, SaleType saleType, UUID customerId,
                        String customerName, BigDecimal creditAmount, boolean historical, LocalDate operationDate,
                        BigDecimal cashRounding) {
        this(id, saleNumber, cashSessionId, sessionNumber, status, subtotalAmount, discountItemsTotal,
            globalDiscountAmount, discountTotal, totalAmount, paymentMethod, amountCash, amountQr, amountReceived,
            changeGiven, description, createdBy, createdAt, voidedAt, voidedBy, voidReason, items, saleType, customerId,
            customerName, creditAmount, historical, operationDate, cashRounding, false);
    }

    public SaleResponse(
        UUID id,
        String saleNumber,
        UUID cashSessionId,
        BigDecimal totalAmount,
        PaymentMethod paymentMethod,
        String description,
        String createdBy,
        Instant createdAt
    ) {
        this(
            id,
            saleNumber,
            cashSessionId,
            null,
            SaleStatus.COMPLETADA,
            totalAmount,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            BigDecimal.ZERO,
            totalAmount,
            paymentMethod,
            paymentMethod == PaymentMethod.EFECTIVO ? totalAmount : BigDecimal.ZERO,
            paymentMethod == PaymentMethod.QR ? totalAmount : BigDecimal.ZERO,
            totalAmount,
            BigDecimal.ZERO,
            description,
            createdBy,
            createdAt,
            null,
            null,
            null,
            Collections.emptyList(),
            SaleType.NORMAL,
            null,
            null,
            BigDecimal.ZERO,
            false,
            null,
            BigDecimal.ZERO,
            false
        );
    }

    public static SaleResponse fromEntity(Sale sale) {
        return of(sale, true);
    }

    // History row without its lines: the detail loads them by id (POS-09)
    public static SaleResponse summary(Sale sale) {
        return of(sale, false);
    }

    private static SaleResponse of(Sale sale, boolean withItems) {
        List<SaleItemResponse> itemResponses = withItems && sale.getItems() != null
            ? sale.getItems().stream()
                .map(SaleItemResponse::fromEntity)
                .collect(Collectors.toList())
            : Collections.emptyList();

        Long sessionNumber = sale.getCashSession() != null ? sale.getCashSession().getSessionNumber() : null;

        return new SaleResponse(
            sale.getId(),
            sale.getSaleNumber(),
            sale.getCashSession() != null ? sale.getCashSession().getId() : null,
            sessionNumber,
            sale.getStatus(),
            sale.getSubtotalAmount(),
            sale.getDiscountItemsTotal(),
            sale.getGlobalDiscountAmount(),
            sale.getDiscountTotal(),
            sale.getTotalAmount(),
            sale.getPaymentMethod(),
            sale.getAmountCash(),
            sale.getAmountQr(),
            sale.getAmountReceived(),
            sale.getChangeGiven(),
            sale.getDescription(),
            sale.getCreatedBy(),
            sale.getCreatedAt(),
            sale.getVoidedAt(),
            sale.getVoidedBy(),
            sale.getVoidReason(),
            itemResponses,
            sale.getSaleType(),
            sale.getCustomer() != null ? sale.getCustomer().getId() : null,
            sale.getCustomer() != null ? sale.getCustomer().getName() : null,
            sale.getCreditAmount(),
            sale.isHistorical(),
            sale.getOperationDate(),
            sale.getCashRounding(),
            sale.isNegativeStockConfirmed()
        );
    }
}
