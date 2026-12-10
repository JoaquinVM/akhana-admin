package com.akhana.akhana_admin.dto;

import java.util.UUID;

/**
 * INV-05: a count of a category; without one, of the products scanned or searched. INV-17: cyclic, of the products
 * the day proposes and are not counted yet.
 */
public record StockCountRequest(UUID categoryId, Boolean cyclic) {
    public StockCountRequest(UUID categoryId) {
        this(categoryId, null);
    }
}
