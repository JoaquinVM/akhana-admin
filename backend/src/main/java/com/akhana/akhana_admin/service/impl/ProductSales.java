package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.model.SaleType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Normal sales per product from the rows of {@code SaleRepository#findReportLines}. Each sale's general discount is
 * spread over its lines like in the report per supplier (P-44: free lines keep their exact amount), so the products of
 * a period add up to its sales. The dashboard's top products (DSH-03), the ABC of the cyclic count (INV-17) and the
 * inventory reports (INV-21) read the same sums.
 */
final class ProductSales {

    /** What a product sold in normal sales: quantity in base units, total after discounts, cost and profit. */
    static final class Sums {
        final String name;
        BigDecimal quantity = BigDecimal.ZERO;
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;

        Sums(String name) {
            this.name = name;
        }

        BigDecimal totalMoney() {
            return total.setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal profit() {
            return totalMoney().subtract(cost.setScale(2, RoundingMode.HALF_UP));
        }
    }

    private ProductSales() {
    }

    static Map<UUID, Sums> normalSalesByProduct(List<Object[]> lines) {
        return normalSalesByProduct(lines, line -> true);
    }

    /** The same, keeping only the lines that pass {@code keep}, once each sale's discount was spread over all of them. */
    static Map<UUID, Sums> normalSalesByProduct(List<Object[]> lines, Predicate<Object[]> keep) {
        Map<UUID, Sums> products = new HashMap<>();
        List<Object[]> normalSales = lines.stream()
            .filter(line -> SaleType.NORMAL.name().equals(line[GeneralDiscount.SALE_TYPE]))
            .toList();
        GeneralDiscount.forEachLine(normalSales, (line, lineTotal) -> {
            // Pending, unidentified and third-party lines are not sales of a product (POS-12, POS-13)
            if (!Boolean.TRUE.equals(line[GeneralDiscount.NORMAL_LINE]) || !keep.test(line)) {
                return;
            }
            Sums product = products.computeIfAbsent((UUID) line[GeneralDiscount.PRODUCT_ID],
                id -> new Sums((String) line[GeneralDiscount.PRODUCT_NAME]));
            product.quantity = product.quantity.add((BigDecimal) line[GeneralDiscount.QUANTITY]);
            product.total = product.total.add(lineTotal);
            product.cost = product.cost.add((BigDecimal) line[GeneralDiscount.COST]);
        });
        return products;
    }
}
