package com.akhana.akhana_admin.dto;

import com.akhana.akhana_admin.model.SaleUnit;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * INV-19 · Para pedir: the products under their minimum, counting what is on its way, by supplier, with the
 * parameters they were calculated with.
 */
public record ReorderResponse(
    InventorySettingsResponse settings,
    int products,
    List<SupplierGroup> suppliers
) {
    /**
     * A supplier and its products to order. supplierId is null for the products without supplier, which cannot be
     * ordered from here. whatsappPhone is the phone as WhatsApp takes it (591 and the 8 digits of a cell phone), null
     * when it has none that works. leadDays are the days it takes, measured with its purchases or the default ones.
     */
    public record SupplierGroup(
        UUID supplierId,
        String supplierName,
        String phone,
        String whatsappPhone,
        int leadDays,
        boolean leadMeasured,
        BigDecimal estimatedTotal,
        List<Row> rows
    ) {
    }

    /**
     * A product under its minimum: stock, what is on its way and the minimum in force (by hand or suggested), its daily
     * sale, and what to order in base units, in the package of its last purchase when it is still active (null: by
     * unit or kilo). unitCost is the cost of the system for one package (or base unit), as Compras proposes it.
     */
    public record Row(
        UUID productId,
        String code,
        String name,
        SaleUnit saleUnit,
        BigDecimal stock,
        BigDecimal incoming,
        BigDecimal minimum,
        BigDecimal suggestedMinimum,
        boolean manualMinimum,
        BigDecimal dailySales,
        BigDecimal quantity,
        OrderPackage orderPackage,
        BigDecimal packageQuantity,
        BigDecimal unitCost,
        BigDecimal estimatedSubtotal,
        List<StockItemResponse.PackageItem> packages
    ) {
    }

    public record OrderPackage(UUID id, String name, BigDecimal baseQuantity) {
    }
}
