package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.dto.CycleCountPlanResponse;
import com.akhana.akhana_admin.dto.InventoryAlertsResponse;
import com.akhana.akhana_admin.model.Product;
import com.akhana.akhana_admin.model.ProductStatus;
import com.akhana.akhana_admin.repository.ProductRepository;
import com.akhana.akhana_admin.repository.ReplenishmentRepository;
import com.akhana.akhana_admin.service.CycleCountService;
import com.akhana.akhana_admin.service.InventoryAnalysisService;
import com.akhana.akhana_admin.service.ReplenishmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** INV-20: the inventory alerts of the dashboard, with the same numbers as Para pedir, Existencias and Conteo. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryAnalysisServiceImpl implements InventoryAnalysisService {

    /** Decision D7: without sales or consumptions in these days, for products that exist since before them. */
    static final int WITHOUT_MOVEMENT_DAYS = 90;

    private final ProductRepository productRepository;
    private final ReplenishmentRepository replenishmentRepository;
    private final ReplenishmentService replenishmentService;
    private final CycleCountService cycleCountService;
    private final Clock clock;

    @Override
    public InventoryAlertsResponse getAlerts() {
        LocalDate today = StoreFormat.today(clock);
        List<Product> controlled = productRepository.findByStatusNotOrderByNameAsc(ProductStatus.ELIMINADO).stream()
            .filter(p -> InventoryServiceImpl.CONTROLLED.equals(InventoryServiceImpl.statusOf(p)))
            .toList();
        int negative = (int) controlled.stream()
            .filter(p -> p.getStockQuantity() != null && p.getStockQuantity().signum() < 0)
            .count();

        Set<UUID> moved = new HashSet<>();
        for (Object[] row : replenishmentRepository.sumDemand(today.minusDays(WITHOUT_MOVEMENT_DAYS - 1L), today)) {
            if (row[1] != null && ((BigDecimal) row[1]).signum() > 0) {
                moved.add((UUID) row[0]);
            }
        }
        Instant existingSince = today.minusDays(WITHOUT_MOVEMENT_DAYS).atStartOfDay(StoreFormat.STORE_ZONE).toInstant();
        List<Product> withoutMovement = controlled.stream()
            .filter(p -> p.getStockQuantity() != null && p.getStockQuantity().signum() > 0)
            .filter(p -> p.getCreatedAt() != null && p.getCreatedAt().isBefore(existingSince))
            .filter(p -> !moved.contains(p.getId()))
            .toList();
        BigDecimal value = withoutMovement.stream()
            .map(p -> Objects.requireNonNullElse(p.getStockValue(), BigDecimal.ZERO))
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .setScale(2, RoundingMode.HALF_UP);

        CycleCountPlanResponse plan = cycleCountService.getPlan();
        return new InventoryAlertsResponse(replenishmentService.countBelowMinimum(), negative, withoutMovement.size(),
            value, plan.items().size(), plan.pending());
    }
}
