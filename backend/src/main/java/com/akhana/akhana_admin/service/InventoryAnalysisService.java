package com.akhana.akhana_admin.service;

import com.akhana.akhana_admin.dto.InventoryAlertsResponse;
import com.akhana.akhana_admin.dto.InventoryReportResponse;

import java.time.LocalDate;

/** INV-20, INV-21: the inventory alerts of the dashboard and the inventory reports. */
public interface InventoryAnalysisService {

    InventoryAlertsResponse getAlerts();

    /** INV-21: by product, category and supplier, for a range of store days (by default, the last 90). */
    InventoryReportResponse getReport(LocalDate from, LocalDate to);
}
