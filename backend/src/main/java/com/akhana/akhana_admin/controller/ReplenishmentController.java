package com.akhana.akhana_admin.controller;

import com.akhana.akhana_admin.dto.*;
import com.akhana.akhana_admin.model.User;
import com.akhana.akhana_admin.service.ReplenishmentService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * V2 · Inventario · Para pedir (INV-19) with its parameters, and the minimum by hand (INV-04), which Existencias and
 * Para pedir both fix (P-33: each screen can do everything in it).
 */
@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class ReplenishmentController {

    private final ReplenishmentService replenishmentService;

    @PreAuthorize("hasAuthority('INVENTORY_REORDER')")
    @GetMapping("/reorder")
    public ResponseEntity<ReorderResponse> getReorder() {
        return ResponseEntity.ok(replenishmentService.getReorder());
    }

    @PreAuthorize("hasAuthority('INVENTORY_REORDER')")
    @PostMapping("/reorder/purchases")
    public ResponseEntity<ReorderPurchaseResponse> order(@Valid @RequestBody ReorderPurchaseRequest request,
                                                         Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(replenishmentService.orderFromSupplier(request, username(authentication)));
    }

    @PreAuthorize("hasAuthority('INVENTORY_REORDER')")
    @GetMapping("/settings")
    public ResponseEntity<InventorySettingsResponse> getSettings() {
        return ResponseEntity.ok(replenishmentService.getSettings());
    }

    @PreAuthorize("hasAuthority('INVENTORY_REORDER')")
    @PutMapping("/settings")
    public ResponseEntity<InventorySettingsResponse> updateSettings(@Valid @RequestBody InventorySettingsRequest request,
                                                                    Authentication authentication) {
        return ResponseEntity.ok(replenishmentService.updateSettings(request, username(authentication)));
    }

    @PreAuthorize("hasAnyAuthority('INVENTORY_STOCK', 'INVENTORY_REORDER')")
    @PutMapping("/products/{productId}/minimum")
    public ResponseEntity<StockMinimumResponse> setMinimum(@PathVariable UUID productId,
                                                           @RequestBody StockMinimumRequest request,
                                                           Authentication authentication) {
        return ResponseEntity.ok(replenishmentService.setMinimum(productId, request, username(authentication)));
    }

    private static String username(Authentication authentication) {
        return authentication.getPrincipal() instanceof User user ? user.getUsername() : authentication.getName();
    }
}
