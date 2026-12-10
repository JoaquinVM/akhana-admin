package com.akhana.akhana_admin.service;

import com.akhana.akhana_admin.dto.InventoryAlertsResponse;

/** INV-20, INV-21: the inventory alerts of the dashboard and the inventory reports. */
public interface InventoryAnalysisService {

    InventoryAlertsResponse getAlerts();
}
