package com.akhana.akhana_admin.service.impl;

import com.akhana.akhana_admin.dto.CycleCountPlanResponse;
import com.akhana.akhana_admin.model.Product;
import com.akhana.akhana_admin.model.ProductStatus;
import com.akhana.akhana_admin.model.StockCount;
import com.akhana.akhana_admin.model.StockCountStatus;
import com.akhana.akhana_admin.repository.ProductRepository;
import com.akhana.akhana_admin.repository.ReplenishmentRepository;
import com.akhana.akhana_admin.repository.SaleRepository;
import com.akhana.akhana_admin.repository.StockCountRepository;
import com.akhana.akhana_admin.service.CycleCountService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * INV-17: the cyclic count. The products that control their stock are classified by their normal-sale profit of the
 * last 90 days up to yesterday: A until 80 % of the profit, B until 95 %, C the rest (and those without profit). Each
 * one is due 14, 30 or 90 days after its last count (or its initial load). The list of the day is computed with the
 * counts of before today, so it does not change while the day's counts are done, and takes the most overdue products
 * up to the daily quota A/14 + B/30 + C/90 (decision D6).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CycleCountServiceImpl implements CycleCountService {

    static final int PROFIT_DAYS = 90;
    static final BigDecimal A_SHARE = new BigDecimal("0.80");
    static final BigDecimal B_SHARE = new BigDecimal("0.95");
    static final int ACCURACY_DAYS = 90;

    /** The days between counts of each class: every 2 weeks, every month and every quarter. */
    enum AbcClass {
        A(14), B(30), C(90);

        final int days;

        AbcClass(int days) {
            this.days = days;
        }
    }

    private final ProductRepository productRepository;
    private final SaleRepository saleRepository;
    private final ReplenishmentRepository replenishmentRepository;
    private final StockCountRepository stockCountRepository;
    private final Clock clock;

    /** A product with its class and when it is due, as of the start of today. */
    record Planned(Product product, AbcClass abcClass, BigDecimal profit, Instant lastCountedAt, LocalDate dueDate,
                   long overdueDays, boolean countedToday) {
    }

    @Override
    public CycleCountPlanResponse getPlan() {
        LocalDate today = StoreFormat.today(clock);
        Plan plan = plan(today);
        Optional<StockCount> open = stockCountRepository
            .findFirstByCyclicTrueAndStatusOrderByCreatedAtDesc(StockCountStatus.ABIERTO);
        List<CycleCountPlanResponse.Item> items = plan.today().stream()
            .map(p -> new CycleCountPlanResponse.Item(p.product().getId(), p.product().getCode(), p.product().getName(),
                p.product().getCategory() != null ? p.product().getCategory().getName() : null, p.abcClass().name(),
                p.profit(), p.lastCountedAt(), p.dueDate(), p.overdueDays(), p.countedToday()))
            .toList();
        int pending = (int) plan.today().stream().filter(p -> !p.countedToday()).count();
        return new CycleCountPlanResponse(today, plan.quota(), plan.count(AbcClass.A), plan.count(AbcClass.B),
            plan.count(AbcClass.C), plan.due(), pending, open.map(StockCount::getId).orElse(null),
            open.map(StockCount::getCountNumber).orElse(null), items, accuracy(today));
    }

    @Override
    public List<UUID> pendingToday() {
        return plan(StoreFormat.today(clock)).today().stream()
            .filter(p -> !p.countedToday())
            .map(p -> p.product().getId())
            .toList();
    }

    /** The classes of every product that controls its stock, how many are due and the list of the day. */
    record Plan(Map<AbcClass, Integer> classes, int due, int quota, List<Planned> today) {
        int count(AbcClass abcClass) {
            return classes.getOrDefault(abcClass, 0);
        }
    }

    Plan plan(LocalDate today) {
        Instant startOfToday = today.atStartOfDay(StoreFormat.STORE_ZONE).toInstant();
        // What controls its stock since before today: a first count confirmed today changes neither the classes, nor the
        // quota, nor the list of the day
        List<Product> products = productRepository.findByStatusNotOrderByNameAsc(ProductStatus.ELIMINADO).stream()
            .filter(p -> InventoryServiceImpl.CONTROLLED.equals(InventoryServiceImpl.statusOf(p)))
            .filter(p -> p.getStockStartedAt().isBefore(startOfToday))
            .toList();
        // Up to yesterday, so the classes do not change during the day
        Map<UUID, ProductSales.Sums> sales = ProductSales.normalSalesByProduct(
            saleRepository.findReportLines(today.minusDays(PROFIT_DAYS), today.minusDays(1)));
        Map<UUID, BigDecimal> profit = new HashMap<>();
        sales.forEach((id, sums) -> profit.put(id, sums.profit()));
        Map<UUID, AbcClass> classes = classify(products, profit);

        Map<UUID, Instant[]> counted = new HashMap<>();
        for (Object[] row : replenishmentRepository.lastConfirmedCounts(startOfToday)) {
            counted.put((UUID) row[0], new Instant[]{instant(row[1]), instant(row[2])});
        }
        List<Planned> due = new ArrayList<>();
        Map<AbcClass, Integer> perClass = new EnumMap<>(AbcClass.class);
        for (Product p : products) {
            AbcClass abcClass = classes.get(p.getId());
            perClass.merge(abcClass, 1, Integer::sum);
            Instant[] lines = counted.getOrDefault(p.getId(), new Instant[2]);
            // The last count before today, or the initial load (or the creation in the V2), whichever is later
            Instant baseline = latest(lines[0], p.getStockStartedAt());
            LocalDate dueDate = StoreFormat.storeDay(baseline).plusDays(abcClass.days);
            long overdue = ChronoUnit.DAYS.between(dueDate, today);
            if (overdue >= 0) {
                boolean countedToday = lines[1] != null && !lines[1].isBefore(startOfToday);
                due.add(new Planned(p, abcClass, profit.getOrDefault(p.getId(), BigDecimal.ZERO.setScale(2)),
                    lines[0] != null ? lines[0] : p.getStockStartedAt(), dueDate, overdue, countedToday));
            }
        }
        due.sort(Comparator.comparingLong(Planned::overdueDays).reversed()
            .thenComparing(Planned::abcClass)
            .thenComparing(p -> p.product().getName(), String.CASE_INSENSITIVE_ORDER));
        int quota = dailyQuota(perClass.getOrDefault(AbcClass.A, 0), perClass.getOrDefault(AbcClass.B, 0),
            perClass.getOrDefault(AbcClass.C, 0));
        return new Plan(perClass, due.size(), quota, due.subList(0, Math.min(quota, due.size())));
    }

    /**
     * A until 80 % of the positive profit (counting the profit before it), B until 95 %, C the rest; without profit, C.
     * Ties go by name so the classes do not jump between equal products.
     */
    static Map<UUID, AbcClass> classify(List<Product> products, Map<UUID, BigDecimal> profit) {
        List<Product> byProfit = new ArrayList<>(products);
        byProfit.sort(Comparator.comparing((Product p) -> profit.getOrDefault(p.getId(), BigDecimal.ZERO)).reversed()
            .thenComparing(Product::getName, String.CASE_INSENSITIVE_ORDER));
        BigDecimal total = byProfit.stream().map(p -> profit.getOrDefault(p.getId(), BigDecimal.ZERO))
            .filter(v -> v.signum() > 0).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<UUID, AbcClass> classes = new HashMap<>();
        BigDecimal before = BigDecimal.ZERO;
        for (Product p : byProfit) {
            BigDecimal own = profit.getOrDefault(p.getId(), BigDecimal.ZERO);
            AbcClass abcClass;
            if (own.signum() <= 0 || total.signum() == 0) {
                abcClass = AbcClass.C;
            } else if (before.compareTo(total.multiply(A_SHARE)) < 0) {
                abcClass = AbcClass.A;
            } else if (before.compareTo(total.multiply(B_SHARE)) < 0) {
                abcClass = AbcClass.B;
            } else {
                abcClass = AbcClass.C;
            }
            classes.put(p.getId(), abcClass);
            if (own.signum() > 0) {
                before = before.add(own);
            }
        }
        return classes;
    }

    /** A/14 + B/30 + C/90 products a day, up to the next whole one: (45 A + 21 B + 7 C) ÷ 630. */
    static int dailyQuota(int a, int b, int c) {
        int weighted = 45 * a + 21 * b + 7 * c;
        return (weighted + 629) / 630;
    }

    private CycleCountPlanResponse.Accuracy accuracy(LocalDate today) {
        Instant since = today.minusDays(ACCURACY_DAYS - 1L).atStartOfDay(StoreFormat.STORE_ZONE).toInstant();
        Object[] row = replenishmentRepository.countAccuracy(since).getFirst();
        int countedProducts = ((Number) row[0]).intValue();
        int exactProducts = ((Number) row[1]).intValue();
        BigDecimal percent = countedProducts == 0 ? null
            : BigDecimal.valueOf(exactProducts * 100L).divide(BigDecimal.valueOf(countedProducts), 1, RoundingMode.HALF_UP);
        BigDecimal difference = row[2] != null ? ((BigDecimal) row[2]).setScale(2, RoundingMode.HALF_UP)
            : BigDecimal.ZERO.setScale(2);
        return new CycleCountPlanResponse.Accuracy(ACCURACY_DAYS, countedProducts, exactProducts, percent, difference);
    }

    private static Instant latest(Instant a, Instant b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.isAfter(b) ? a : b;
    }

    /** A timestamp of a native query, as the driver gives it. */
    static Instant instant(Object value) {
        if (value == null) return null;
        if (value instanceof Instant i) return i;
        if (value instanceof Timestamp t) return t.toInstant();
        if (value instanceof OffsetDateTime o) return o.toInstant();
        if (value instanceof java.time.ZonedDateTime z) return z.toInstant();
        throw new IllegalStateException("Fecha inesperada: " + value.getClass());
    }
}
