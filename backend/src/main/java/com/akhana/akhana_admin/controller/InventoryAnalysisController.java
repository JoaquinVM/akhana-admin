package com.akhana.akhana_admin.controller;

import com.akhana.akhana_admin.dto.CycleCountPlanResponse;
import com.akhana.akhana_admin.dto.InventoryAlertsResponse;
import com.akhana.akhana_admin.service.CycleCountService;
import com.akhana.akhana_admin.service.InventoryAnalysisService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * V2 · Inventario: the cyclic count of the day (INV-17) and the alerts of the dashboard (INV-20), each with the
 * permission of its screen (P-33).
 */
@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class InventoryAnalysisController {

    private final CycleCountService cycleCountService;
    private final InventoryAnalysisService inventoryAnalysisService;

    // INV-17: in Conteo
    @PreAuthorize("hasAuthority('INVENTORY_COUNTS')")
    @GetMapping("/cycle-count")
    public ResponseEntity<CycleCountPlanResponse> getCycleCount() {
        return ResponseEntity.ok(cycleCountService.getPlan());
    }

    // INV-20: in the dashboard, the administrator's home
    @PreAuthorize("hasAuthority('DASHBOARD')")
    @GetMapping("/alerts")
    public ResponseEntity<InventoryAlertsResponse> getAlerts() {
        return ResponseEntity.ok(inventoryAnalysisService.getAlerts());
    }
}
