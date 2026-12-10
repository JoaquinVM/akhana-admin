package com.akhana.akhana_admin.service;

import com.akhana.akhana_admin.dto.CycleCountPlanResponse;

import java.util.List;
import java.util.UUID;

/** INV-17: the cyclic count, by the ABC of the profit, and the accuracy of the counts. */
public interface CycleCountService {

    CycleCountPlanResponse getPlan();

    /** The products of today's list not counted yet, which a cyclic count lists. */
    List<UUID> pendingToday();
}
