package com.akhana.akhana_admin.dto;

import com.akhana.akhana_admin.model.SaleUnit;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * INV-21: the inventory of the products that control their stock, by product, category and supplier, for a range of
 * store days (by default, the last 90). Value at cost and at sale price at the end of the range; sold (normal and at-cost
 * sales, net of voids) and average stock (of the balances at the end of each day) from the kardex, since the product
 * controls its stock; rotation = sold ÷ average stock; profit of the normal sales of those days and profit per Bs in
 * stock = profit ÷ average stock at cost; days of coverage = stock ÷ what sells a day.
 */
public record InventoryReportResponse(
    LocalDate from,
    LocalDate to,
    Row totals,
    List<Row> products,
    List<Row> categories,
    List<Row> suppliers
) {
    /**
     * A product, a category or a supplier. The quantities (stock, sold, average, rotation in units) and the days only
     * come with a product: units of different products do not add up. Rotation, profit per Bs and coverage are null
     * when there is nothing to divide by.
     */
    public record Row(
        UUID id,
        String code,
        String name,
        String categoryName,
        String supplierName,
        SaleUnit saleUnit,
        int productCount,
        Integer days,
        BigDecimal stock,
        BigDecimal stockValue,
        BigDecimal saleValue,
        BigDecimal soldQuantity,
        BigDecimal soldCost,
        BigDecimal averageQuantity,
        BigDecimal averageValue,
        BigDecimal rotationUnits,
        BigDecimal rotationValue,
        BigDecimal profit,
        BigDecimal profitPerBs,
        BigDecimal coverageDays
    ) {
    }
}
