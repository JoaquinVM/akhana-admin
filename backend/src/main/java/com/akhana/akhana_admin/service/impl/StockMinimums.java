package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.model.InventorySettings;
import com.akhana.akhana_admin.model.Product;
import com.akhana.akhana_admin.model.ProductMinimumChange;
import com.akhana.akhana_admin.model.SaleUnit;
import com.akhana.akhana_admin.repository.InventorySettingsRepository;
import com.akhana.akhana_admin.repository.ProductMinimumChangeRepository;
import com.akhana.akhana_admin.repository.ReplenishmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * INV-04: the suggested minimum of each product. Daily sale of the last days of the window (60) × (days its supplier
 * takes + days of cushion (7)), up to the next whole unit (kilos: to the gram). The minimum fixed by hand wins.
 * Everything is read once per {@link Snapshot}, so a screen with every product runs a handful of queries.
 */
@Component
@RequiredArgsConstructor
public class StockMinimums {

    /** Decision D3: the supplier's days are the average of its last 5 delivered purchases. */
    static final int LEAD_TIME_SAMPLE = 5;
    /** Decision D2: a product newer than the window divides by the days it exists, at least 7. */
    static final int MIN_DIVISOR_DAYS = 7;

    private final ReplenishmentRepository replenishmentRepository;
    private final ProductMinimumChangeRepository minimumChangeRepository;
    private final InventorySettingsRepository settingsRepository;
    private final Clock clock;

    /**
     * The minimum of a product: its daily sale (3 decimals, to show), what it sold in the days it is divided by, the
     * days its supplier takes and whether they were measured with its purchases (false: the default days), the
     * suggested minimum, the one fixed by hand (null: none) and the one in force.
     */
    public record Minimum(BigDecimal dailySales, BigDecimal sold, long salesDays, int leadDays, boolean leadMeasured,
                          BigDecimal suggested, BigDecimal manual, BigDecimal minimum) {
        public boolean isManual() {
            return manual != null;
        }
    }

    /**
     * INV-19: what Para pedir lists and Existencias marks: an active product whose stock and what is on its way are
     * under a minimum above 0 (a minimum of 0 is never ordered).
     */
    public static boolean isBelow(Product product, BigDecimal stock, BigDecimal incoming, Minimum minimum) {
        return product.getStatus() == com.akhana.akhana_admin.model.ProductStatus.ACTIVO
            && minimum.minimum().signum() > 0
            && stock.add(incoming).compareTo(minimum.minimum()) < 0;
    }

    public InventorySettings settings() {
        return settingsRepository.findById(InventorySettings.SINGLE_ROW)
            .orElseThrow(() -> new IllegalStateException("Faltan los parámetros del inventario."));
    }

    public Snapshot snapshot() {
        InventorySettings settings = settings();
        LocalDate today = StoreFormat.today(clock);
        Map<UUID, BigDecimal> demand = new HashMap<>();
        for (Object[] row : replenishmentRepository.sumDemand(today.minusDays(settings.getSalesWindowDays() - 1L), today)) {
            demand.put((UUID) row[0], (BigDecimal) row[1]);
        }
        Map<UUID, Integer> lead = new HashMap<>();
        for (Object[] row : replenishmentRepository.averageLeadDays(LEAD_TIME_SAMPLE)) {
            lead.put((UUID) row[0], ((BigDecimal) row[1]).setScale(0, RoundingMode.CEILING).intValueExact());
        }
        Map<UUID, BigDecimal> manual = new HashMap<>();
        for (ProductMinimumChange change : minimumChangeRepository.findCurrent()) {
            if (change.getMinimumQuantity() != null) {
                manual.put(change.getProductId(), change.getMinimumQuantity());
            }
        }
        return new Snapshot(settings, today, demand, lead, manual);
    }

    /** What was read for one screen: the parameters, the sales of the window, the suppliers' days and the minimums by hand. */
    public static final class Snapshot {
        private final InventorySettings settings;
        private final LocalDate today;
        private final Map<UUID, BigDecimal> demand;
        private final Map<UUID, Integer> leadDays;
        private final Map<UUID, BigDecimal> manual;

        Snapshot(InventorySettings settings, LocalDate today, Map<UUID, BigDecimal> demand, Map<UUID, Integer> leadDays,
                 Map<UUID, BigDecimal> manual) {
            this.settings = settings;
            this.today = today;
            this.demand = demand;
            this.leadDays = leadDays;
            this.manual = manual;
        }

        public InventorySettings settings() {
            return settings;
        }

        /** The days the supplier takes, measured with its last delivered purchases or, without any, the default ones. */
        public int leadDaysOf(UUID supplierId) {
            Integer measured = supplierId != null ? leadDays.get(supplierId) : null;
            return measured != null ? measured : settings.getDefaultLeadDays();
        }

        public boolean leadMeasured(UUID supplierId) {
            return supplierId != null && leadDays.containsKey(supplierId);
        }

        public Minimum minimumOf(Product product) {
            BigDecimal sold = demand.getOrDefault(product.getId(), BigDecimal.ZERO);
            if (sold.signum() < 0) {
                sold = BigDecimal.ZERO;
            }
            long days = salesDays(product);
            UUID supplierId = product.getSupplier() != null ? product.getSupplier().getId() : null;
            int lead = leadDaysOf(supplierId);
            // Multiplied before dividing, so 40 sold in 60 days for 15 days is 10, not 10.000005 rounded up to 11
            BigDecimal suggested = divideUp(sold.multiply(BigDecimal.valueOf((long) lead + settings.getSafetyDays())),
                days, product.getSaleUnit());
            BigDecimal byHand = manual.get(product.getId());
            return new Minimum(sold.divide(BigDecimal.valueOf(days), 3, RoundingMode.HALF_UP), sold, days, lead,
                leadMeasured(supplierId), suggested, byHand, byHand != null ? byHand : suggested);
        }

        /**
         * INV-19 (decision D1): what to order so that, with what is in stock and on its way, it reaches the minimum
         * and the days of sales an order covers, up to the next whole unit (kilos: to the gram). Zero when nothing
         * is missing.
         */
        public BigDecimal orderQuantity(Product product, Minimum minimum, BigDecimal available) {
            BigDecimal days = BigDecimal.valueOf(minimum.salesDays());
            BigDecimal missingTimesDays = minimum.minimum().subtract(available).multiply(days)
                .add(minimum.sold().multiply(BigDecimal.valueOf(settings.getOrderCoverDays())));
            return missingTimesDays.signum() > 0
                ? divideUp(missingTimesDays, minimum.salesDays(), product.getSaleUnit())
                : BigDecimal.ZERO.setScale(3);
        }

        // Decision D2: the days of the window, or the days the product exists if it is newer (at least 7)
        private long salesDays(Product product) {
            long days = settings.getSalesWindowDays();
            if (product.getCreatedAt() != null) {
                long existing = ChronoUnit.DAYS.between(StoreFormat.storeDay(product.getCreatedAt()), today) + 1;
                days = Math.min(days, Math.max(existing, MIN_DIVISOR_DAYS));
            }
            return days;
        }
    }

    /** a ÷ days up to the next whole unit, or to the gram for a product by kilo (CAT-14), with 3 decimals as the stock. */
    static BigDecimal divideUp(BigDecimal quantity, long days, SaleUnit unit) {
        return quantity.divide(BigDecimal.valueOf(days), unit == SaleUnit.KILOGRAM ? 3 : 0, RoundingMode.CEILING)
            .setScale(3);
    }
}
