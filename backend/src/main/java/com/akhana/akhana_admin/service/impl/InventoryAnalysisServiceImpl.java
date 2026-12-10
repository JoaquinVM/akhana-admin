package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.dto.CycleCountPlanResponse;
import com.akhana.akhana_admin.dto.InventoryAlertsResponse;
import com.akhana.akhana_admin.dto.InventoryReportResponse;
import com.akhana.akhana_admin.model.Product;
import com.akhana.akhana_admin.model.ProductStatus;
import com.akhana.akhana_admin.model.StockMovementType;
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
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * INV-20: the inventory alerts of the dashboard, with the same numbers as Para pedir, Existencias and Conteo.
 * INV-21: the inventory reports (decision D8).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryAnalysisServiceImpl implements InventoryAnalysisService {

    /** Decision D7: without sales or consumptions in these days, for products that exist since before them. */
    static final int WITHOUT_MOVEMENT_DAYS = 90;
    /** INV-21: the range of the reports by default, and the longest one, as the other reports. */
    static final int REPORT_DAYS = 90;
    static final int MAX_REPORT_DAYS = 366;
    static final String WITHOUT_CATEGORY = "Sin categoría";
    static final String WITHOUT_SUPPLIER = "Sin proveedor";
    /**
     * What is sold: normal and at-cost sales, net of their voids and of customer returns (INV-13) and their voids
     * (consumptions are not sold). A return taken as waste also comes off what was sold: its waste exit is not a sale.
     */
    private static final Set<String> SOLD = Set.of(StockMovementType.SALE.name(), StockMovementType.AT_COST_SALE.name(),
        StockMovementType.SALE_VOID.name(), StockMovementType.CUSTOMER_RETURN.name(),
        StockMovementType.CUSTOMER_RETURN_VOID.name());
    private static final int EXACT = 8;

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

    // ---------------------------------------------------------------------------------------------------------------
    // INV-21

    @Override
    public InventoryReportResponse getReport(LocalDate from, LocalDate to) {
        LocalDate today = StoreFormat.today(clock);
        // Up to today: the stock of a day still to come is not known
        LocalDate end = to != null && !to.isAfter(today) ? to : today;
        LocalDate start = from != null ? from : end.minusDays(REPORT_DAYS - 1L);
        if (start.isAfter(end)) {
            throw new IllegalArgumentException("La fecha desde no puede ser posterior a la fecha hasta.");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_REPORT_DAYS) {
            throw new IllegalArgumentException("El rango del reporte no puede superar un año.");
        }
        Instant startInstant = start.atStartOfDay(StoreFormat.STORE_ZONE).toInstant();
        Instant endInstant = end.plusDays(1).atStartOfDay(StoreFormat.STORE_ZONE).toInstant();

        List<Product> products = productRepository.findByStatusNotOrderByNameAsc(ProductStatus.ELIMINADO).stream()
            .filter(p -> InventoryServiceImpl.CONTROLLED.equals(InventoryServiceImpl.statusOf(p)))
            .toList();
        Map<UUID, LocalDate> spanStart = new HashMap<>();
        for (Product p : products) {
            LocalDate started = StoreFormat.storeDay(p.getStockStartedAt());
            spanStart.put(p.getId(), started.isAfter(start) ? started : start);
        }
        Map<UUID, BigDecimal[]> opening = new HashMap<>();
        for (Object[] row : replenishmentRepository.balancesBefore(startInstant)) {
            opening.put((UUID) row[0], new BigDecimal[]{(BigDecimal) row[1], (BigDecimal) row[2]});
        }
        Map<UUID, List<Object[]>> movements = new HashMap<>();
        for (Object[] row : replenishmentRepository.movementsBetween(startInstant, endInstant)) {
            movements.computeIfAbsent((UUID) row[0], k -> new ArrayList<>()).add(row);
        }
        // The profit of the normal sales of the days each product controls its stock
        Map<UUID, ProductSales.Sums> sales = ProductSales.normalSalesByProduct(
            replenishmentRepository.findSaleLinesByDay(start, end), line -> {
                LocalDate first = spanStart.get((UUID) line[GeneralDiscount.PRODUCT_ID]);
                return first != null && !LocalDate.parse((String) line[GeneralDiscount.MONTH]).isBefore(first);
            });

        List<Figures> figures = products.stream()
            .map(p -> figures(p, start, end, spanStart.get(p.getId()),
                opening.getOrDefault(p.getId(), new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO}),
                movements.getOrDefault(p.getId(), List.of()), sales.get(p.getId())))
            .toList();

        List<InventoryReportResponse.Row> productRows = figures.stream().map(Figures::row).toList();
        List<InventoryReportResponse.Row> categories = groups(figures,
            f -> f.product().getCategory() != null ? f.product().getCategory().getId() : null,
            f -> f.product().getCategory() != null ? f.product().getCategory().getName() : WITHOUT_CATEGORY);
        List<InventoryReportResponse.Row> suppliers = groups(figures,
            f -> f.product().getSupplier() != null ? f.product().getSupplier().getId() : null,
            f -> f.product().getSupplier() != null ? f.product().getSupplier().getName() : WITHOUT_SUPPLIER);
        InventoryReportResponse.Row totals = group(null, "Total", figures);
        return new InventoryReportResponse(start, end, totals, productRows, categories, suppliers);
    }

    /**
     * The figures of one product: its balance at the end of the range, and from the day it controls its stock (or the
     * first of the range) the sum of the balances at the end of each day, what was sold and its profit.
     */
    record Figures(Product product, int days, BigDecimal stock, BigDecimal stockValue, BigDecimal balanceSum,
                   BigDecimal valueSum, BigDecimal soldQuantity, BigDecimal soldCost, BigDecimal profit) {

        BigDecimal saleValue() {
            return stock.multiply(product.getSellPrice()).setScale(2, RoundingMode.HALF_UP);
        }

        /** Average stock at cost, unrounded; zero without days. */
        BigDecimal averageValue() {
            return days == 0 ? BigDecimal.ZERO : valueSum.divide(BigDecimal.valueOf(days), EXACT, RoundingMode.HALF_UP);
        }

        /** What sells a day at cost, unrounded. */
        BigDecimal dailyCost() {
            return days == 0 ? BigDecimal.ZERO : soldCost.divide(BigDecimal.valueOf(days), EXACT, RoundingMode.HALF_UP);
        }

        InventoryReportResponse.Row row() {
            Product p = product;
            BigDecimal averageQuantity = days == 0 ? null
                : balanceSum.divide(BigDecimal.valueOf(days), 3, RoundingMode.HALF_UP);
            BigDecimal days_ = BigDecimal.valueOf(days);
            BigDecimal rotationUnits = days > 0 && balanceSum.signum() > 0
                ? soldQuantity.multiply(days_).divide(balanceSum, 2, RoundingMode.HALF_UP) : null;
            BigDecimal rotationValue = days > 0 && valueSum.signum() > 0
                ? soldCost.multiply(days_).divide(valueSum, 2, RoundingMode.HALF_UP) : null;
            BigDecimal profitPerBs = days > 0 && valueSum.signum() > 0
                ? profit.multiply(days_).divide(valueSum, 2, RoundingMode.HALF_UP) : null;
            BigDecimal coverage = soldQuantity.signum() > 0
                ? stock.max(BigDecimal.ZERO).multiply(days_).divide(soldQuantity, 0, RoundingMode.HALF_UP) : null;
            return new InventoryReportResponse.Row(p.getId(), p.getCode(), p.getName(),
                p.getCategory() != null ? p.getCategory().getName() : null,
                p.getSupplier() != null ? p.getSupplier().getName() : null, p.getSaleUnit(), 1, days,
                stock.setScale(3, RoundingMode.HALF_UP), stockValue.setScale(2, RoundingMode.HALF_UP), saleValue(),
                soldQuantity.setScale(3, RoundingMode.HALF_UP), soldCost.setScale(2, RoundingMode.HALF_UP),
                averageQuantity, days == 0 ? null : averageValue().setScale(2, RoundingMode.HALF_UP),
                rotationUnits, rotationValue, profit.setScale(2, RoundingMode.HALF_UP), profitPerBs, coverage);
        }
    }

    private static Figures figures(Product product, LocalDate start, LocalDate end, LocalDate first,
                                   BigDecimal[] opening, List<Object[]> rows, ProductSales.Sums sales) {
        BigDecimal quantity = opening[0];
        BigDecimal value = opening[1];
        BigDecimal balanceSum = BigDecimal.ZERO;
        BigDecimal valueSum = BigDecimal.ZERO;
        BigDecimal soldQuantity = BigDecimal.ZERO;
        BigDecimal soldCost = BigDecimal.ZERO;
        int days = 0;
        int next = 0;
        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            while (next < rows.size()
                && !StoreFormat.storeDay(CycleCountServiceImpl.instant(rows.get(next)[1])).isAfter(day)) {
                Object[] row = rows.get(next++);
                quantity = (BigDecimal) row[5];
                value = (BigDecimal) row[6];
                if (!day.isBefore(first) && SOLD.contains((String) row[2])) {
                    soldQuantity = soldQuantity.subtract((BigDecimal) row[3]);
                    soldCost = soldCost.subtract((BigDecimal) row[4]);
                }
            }
            if (!day.isBefore(first)) {
                balanceSum = balanceSum.add(quantity);
                valueSum = valueSum.add(value);
                days++;
            }
        }
        BigDecimal profit = sales != null ? sales.profit() : BigDecimal.ZERO;
        return new Figures(product, days, quantity, value, balanceSum, valueSum, soldQuantity, soldCost, profit);
    }

    private static List<InventoryReportResponse.Row> groups(List<Figures> figures,
                                                            java.util.function.Function<Figures, UUID> id,
                                                            java.util.function.Function<Figures, String> name) {
        Map<String, List<Figures>> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        Map<String, UUID> ids = new HashMap<>();
        for (Figures f : figures) {
            String key = name.apply(f);
            byName.computeIfAbsent(key, k -> new ArrayList<>()).add(f);
            ids.putIfAbsent(key, id.apply(f));
        }
        List<InventoryReportResponse.Row> rows = new ArrayList<>();
        byName.forEach((key, members) -> rows.add(group(ids.get(key), key, members)));
        // Without category or supplier at the end
        rows.sort(Comparator.comparing((InventoryReportResponse.Row r) -> r.id() == null));
        return rows;
    }

    /** A category, a supplier or the total: amounts added up, and the ratios of those sums, only in Bs. */
    private static InventoryReportResponse.Row group(UUID id, String name, List<Figures> members) {
        BigDecimal stockValue = BigDecimal.ZERO;
        BigDecimal saleValue = BigDecimal.ZERO;
        BigDecimal soldCost = BigDecimal.ZERO;
        BigDecimal averageValue = BigDecimal.ZERO;
        BigDecimal dailyCost = BigDecimal.ZERO;
        BigDecimal profit = BigDecimal.ZERO;
        for (Figures f : members) {
            stockValue = stockValue.add(f.stockValue());
            saleValue = saleValue.add(f.saleValue());
            soldCost = soldCost.add(f.soldCost());
            averageValue = averageValue.add(f.averageValue());
            dailyCost = dailyCost.add(f.dailyCost());
            profit = profit.add(f.profit());
        }
        BigDecimal rotation = averageValue.signum() > 0 ? soldCost.divide(averageValue, 2, RoundingMode.HALF_UP) : null;
        BigDecimal profitPerBs = averageValue.signum() > 0 ? profit.divide(averageValue, 2, RoundingMode.HALF_UP) : null;
        BigDecimal coverage = dailyCost.signum() > 0
            ? stockValue.max(BigDecimal.ZERO).divide(dailyCost, 0, RoundingMode.HALF_UP) : null;
        return new InventoryReportResponse.Row(id, null, name, null, null, null, members.size(), null, null,
            stockValue.setScale(2, RoundingMode.HALF_UP), saleValue.setScale(2, RoundingMode.HALF_UP), null,
            soldCost.setScale(2, RoundingMode.HALF_UP), null, averageValue.setScale(2, RoundingMode.HALF_UP), null,
            rotation, profit.setScale(2, RoundingMode.HALF_UP), profitPerBs, coverage);
    }
}
