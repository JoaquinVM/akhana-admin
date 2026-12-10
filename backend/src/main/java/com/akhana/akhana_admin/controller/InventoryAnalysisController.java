package com.akhana.akhana_admin.controller;

import com.akhana.akhana_admin.dto.CycleCountPlanResponse;
import com.akhana.akhana_admin.dto.InventoryAlertsResponse;
import com.akhana.akhana_admin.dto.InventoryReportResponse;
import com.akhana.akhana_admin.dto.ReportFile;
import com.akhana.akhana_admin.service.CycleCountService;
import com.akhana.akhana_admin.service.InventoryAnalysisService;
import com.akhana.akhana_admin.service.ReportExportService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * V2 · Inventario: the cyclic count of the day (INV-17), the alerts of the dashboard (INV-20) and Reportes de
 * inventario (INV-21), each with the permission of its screen (P-33).
 */
@RestController
@RequestMapping("/api/inventory")
@RequiredArgsConstructor
public class InventoryAnalysisController {

    private final CycleCountService cycleCountService;
    private final InventoryAnalysisService inventoryAnalysisService;
    private final ReportExportService reportExportService;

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

    // INV-21: only the administrator (table 2.2)
    @PreAuthorize("hasAuthority('INVENTORY_REPORTS')")
    @GetMapping("/reports")
    public ResponseEntity<InventoryReportResponse> getReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(inventoryAnalysisService.getReport(from, to));
    }

    @PreAuthorize("hasAuthority('INVENTORY_REPORTS')")
    @GetMapping("/reports/export")
    public ResponseEntity<byte[]> exportReport(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        ReportFile report = reportExportService.exportInventory(from, to);
        return ResponseEntity.ok()
            .contentType(ReportController.XLSX)
            .header(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(report.fileName()).build().toString())
            .body(report.content());
    }
}
