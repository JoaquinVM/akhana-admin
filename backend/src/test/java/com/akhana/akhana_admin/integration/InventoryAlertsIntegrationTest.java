package com.akhana.akhana_admin.integration;

import com.akhana.akhana_admin.dto.*;
import com.akhana.akhana_admin.model.*;
import com.akhana.akhana_admin.service.*;
import com.akhana.akhana_admin.service.impl.StoreFormat;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * INV-20 against PostgreSQL: the inventory alerts of the dashboard give the same numbers as Para pedir, Existencias and
 * Conteo. Only this test's products control their stock while it runs (rolled back).
 */
@SpringBootTest
@Transactional
class InventoryAlertsIntegrationTest {

    private static final String USER = "it-alerts";

    @Autowired private CashSessionService cashSessionService;
    @Autowired private SaleService saleService;
    @Autowired private PurchaseService purchaseService;
    @Autowired private ProductService productService;
    @Autowired private InventoryService inventoryService;
    @Autowired private ReplenishmentService replenishmentService;
    @Autowired private CycleCountService cycleCountService;
    @Autowired private InventoryAnalysisService analysisService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private String tag;
    private UUID category;
    private UUID supplier;
    private LocalDate today;

    @BeforeEach
    void setUp() {
        Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM cash_sessions WHERE status = 'ABIERTA'", Integer.class);
        assertThat(open).as("La base ya tiene una caja abierta").isZero();
        CashTestDays.movePastSessionsAway(jdbc);
        today = StoreFormat.today(Clock.systemUTC());
        LocalDate day = today.minusDays(2);
        CashTestDays.seedClosedSession(jdbc, day.minusDays(1), "500.00", USER);
        cashSessionService.openSession(new OpenCashRequest(new BigDecimal("500.00"), "Carga", day, null, null), USER);
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        category = jdbc.queryForObject("INSERT INTO categories (name, color, created_by) VALUES (?, '#000000', ?) RETURNING id",
            UUID.class, "IT alerts " + tag, USER);
        supplier = jdbc.queryForObject("INSERT INTO suppliers (name, code, created_by) VALUES (?, ?, ?) RETURNING id",
            UUID.class, "IT Alerts " + tag, "ITA-" + tag, USER);
        jdbc.update("UPDATE product_stocks SET started_at = NULL");
        jdbc.update("UPDATE inventory_settings SET sales_window_days = 60, safety_days = 7, default_lead_days = 7, "
            + "order_cover_days = 14");
        next();
    }

    private void next() {
        entityManager.flush();
        entityManager.clear();
    }

    private ProductResponse product(String code, String cost, String price, int createdDaysAgo) {
        ProductResponse product = productService.createProduct(new ProductRequest("IT" + tag + "-" + code,
            code + " " + tag, category, supplier, null, List.of(), new BigDecimal(cost), new BigDecimal(price),
            ProductStatus.ACTIVO, SaleUnit.UNIT, null, null, null, null), USER);
        // The product reaches the database first, so the update finds it
        next();
        jdbc.update("UPDATE products SET created_at = now() - make_interval(days => ?) WHERE id = ?", createdDaysAgo,
            product.id());
        next();
        return product;
    }

    private void delivered(int daysAgo, int leadDays, UUID product, String quantity, String cost) {
        LocalDate ordered = today.minusDays(daysAgo);
        purchaseService.registerPurchase(new PurchaseRequest(supplier, ordered,
            List.of(new PurchaseItemRequest(product, new BigDecimal(quantity), new BigDecimal(cost), false, null)),
            BigDecimal.ZERO, null, false, null, DeliveryType.EN_TIENDA, DeliveryStatus.ENTREGADO,
            ordered.plusDays(leadDays), null), USER);
        next();
    }

    private void sell(UUID product, String quantity) {
        saleService.registerSale(new SaleDetailRequest(
            List.of(new SaleItemRequest(product, new BigDecimal(quantity), null)), null, PaymentMethod.QR, null, null, null,
            null, null, null, null, null, true), USER);
        next();
    }

    @Test
    @DisplayName("INV-20: bajo mínimo, stock negativo, sin movimiento en 90 días con su valor y conteos de hoy, como en sus pantallas")
    void alertsMatchTheScreens() {
        // Under its minimum: 0.5 a day × (3 + 7) = 5 and 2 left
        ProductResponse tea = product("TEA", "2.00", "4.00", 200);
        delivered(5, 3, tea.id(), "36", "2.00");
        sell(tea.id(), "30");
        inventoryService.adjust(tea.id(), new StockAdjustmentRequest(StockAdjustmentReason.MERMA, new BigDecimal("4"), null), USER);
        next();
        // Negative: sold without stock
        ProductResponse bar = product("BAR", "3.00", "5.00", 1);
        sell(bar.id(), "2");
        // Without movement: exists for 200 days, 10 in stock at Bs 3 and no sale in 90 days; loaded 100 days ago, due
        ProductResponse old = product("OLD", "3.00", "5.00", 200);
        delivered(1, 0, old.id(), "10", "3.00");
        jdbc.update("UPDATE product_stocks SET started_at = now() - interval '100 days' WHERE product_id = ?", old.id());
        next();

        InventoryAlertsResponse alerts = analysisService.getAlerts();
        // Té and the negative Barra, which sells and has nothing
        assertThat(alerts.belowMinimum()).isEqualTo(2);
        assertThat(alerts.negativeStock()).isEqualTo(1);
        assertThat(alerts.withoutMovement()).isEqualTo(1);
        assertThat(alerts.withoutMovementValue()).isEqualByComparingTo("30.00");
        assertThat(alerts.countsToday()).isEqualTo(1);
        assertThat(alerts.countsPending()).isEqualTo(1);

        // The same numbers as the screens
        assertThat(replenishmentService.getReorder().products()).isEqualTo(alerts.belowMinimum());
        List<StockItemResponse> stock = inventoryService.getStock(category);
        assertThat(stock.stream().filter(StockItemResponse::negative).count()).isEqualTo(alerts.negativeStock());
        CycleCountPlanResponse plan = cycleCountService.getPlan();
        assertThat(plan.items()).extracting(CycleCountPlanResponse.Item::productId).containsExactly(old.id());
        assertThat(plan.pending()).isEqualTo(alerts.countsPending());
    }
}
