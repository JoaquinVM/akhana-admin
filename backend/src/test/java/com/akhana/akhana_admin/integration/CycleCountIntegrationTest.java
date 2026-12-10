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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * INV-17 against PostgreSQL: the list of the day by the ABC of the profit, the cyclic count of that list and the
 * accuracy of the confirmed counts. Only this test's products control their stock while it runs (rolled back).
 */
@SpringBootTest
@Transactional
class CycleCountIntegrationTest {

    private static final String USER = "it-cycle";

    @Autowired private CashSessionService cashSessionService;
    @Autowired private SaleService saleService;
    @Autowired private ProductService productService;
    @Autowired private StockCountService countService;
    @Autowired private CycleCountService cycleCountService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private String tag;
    private UUID category;
    private UUID supplier;

    @BeforeEach
    void setUp() {
        Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM cash_sessions WHERE status = 'ABIERTA'", Integer.class);
        assertThat(open).as("La base ya tiene una caja abierta").isZero();
        CashTestDays.movePastSessionsAway(jdbc);
        LocalDate day = StoreFormat.today(Clock.systemUTC()).minusDays(2);
        CashTestDays.seedClosedSession(jdbc, day.minusDays(1), "500.00", USER);
        cashSessionService.openSession(new OpenCashRequest(new BigDecimal("500.00"), "Carga", day, null, null), USER);
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        category = jdbc.queryForObject("INSERT INTO categories (name, color, created_by) VALUES (?, '#000000', ?) RETURNING id",
            UUID.class, "IT cycle " + tag, USER);
        supplier = jdbc.queryForObject("INSERT INTO suppliers (name, code, created_by) VALUES (?, ?, ?) RETURNING id",
            UUID.class, "IT Cycle " + tag, "ITC-" + tag, USER);
        // What other tests left controlling stock waits for its count here, so the quota is only of these products
        jdbc.update("UPDATE product_stocks SET started_at = NULL");
        next();
    }

    private void next() {
        entityManager.flush();
        entityManager.clear();
    }

    /** A product that controls its stock since :days days ago (its initial load). */
    private ProductResponse product(String code, String cost, String price, int days) {
        ProductResponse product = productService.createProduct(new ProductRequest("IT" + tag + "-" + code,
            code + " " + tag, category, supplier, null, List.of(), new BigDecimal(cost), new BigDecimal(price),
            ProductStatus.ACTIVO, SaleUnit.UNIT, null, null, null, null), USER);
        // The product and its stock reach the database first, so the update finds them
        next();
        jdbc.update("UPDATE product_stocks SET started_at = now() - make_interval(days => ?) WHERE product_id = ?",
            days, product.id());
        next();
        return product;
    }

    private void sell(UUID product, String quantity) {
        saleService.registerSale(new SaleDetailRequest(
            List.of(new SaleItemRequest(product, new BigDecimal(quantity), null)), null, PaymentMethod.QR, null, null, null,
            null, null, null, null, null, true), USER);
        next();
    }

    @Test
    @DisplayName("INV-17: la lista del día toma lo más atrasado hasta el cupo; contado hoy sigue en la lista, marcado; mide la exactitud")
    void listOfTheDay() {
        // Miel sells: class A, due 14 days after its load of 40 days ago (26 days overdue)
        ProductResponse honey = product("MIEL", "4.00", "10.00", 40);
        // Sal and Agua do not sell: class C, every 90 days. Sal loaded 100 days ago (10 overdue), Agua 30 (not due)
        ProductResponse salt = product("SAL", "1.00", "2.00", 100);
        product("AGUA", "1.00", "2.00", 30);
        sell(honey.id(), "5");
        jdbc.update("UPDATE product_stocks SET started_at = now() - interval '40 days' WHERE product_id = ?", honey.id());
        next();

        CycleCountPlanResponse plan = cycleCountService.getPlan();
        assertThat(plan.productsA()).isEqualTo(1);
        assertThat(plan.productsC()).isEqualTo(2);
        // 45 × 1 + 7 × 2 = 59 of 630: one product a day
        assertThat(plan.dailyQuota()).isEqualTo(1);
        assertThat(plan.due()).isEqualTo(2);
        assertThat(plan.items()).extracting(CycleCountPlanResponse.Item::productId).containsExactly(honey.id());
        CycleCountPlanResponse.Item item = plan.items().getFirst();
        assertThat(item.abcClass()).isEqualTo("A");
        assertThat(item.overdueDays()).isEqualTo(26);
        assertThat(item.profit()).isEqualByComparingTo("30.00");
        assertThat(item.countedToday()).isFalse();
        assertThat(plan.pending()).isEqualTo(1);

        // «Contar estos»: a cyclic count of the list, blind like any other
        StockCountResponse count = countService.create(new StockCountRequest(null, true), USER);
        next();
        assertThat(count.cyclic()).isTrue();
        assertThat(count.products()).extracting(StockCountResponse.CountProduct::productId).containsExactly(honey.id());
        assertThatThrownBy(() -> countService.create(new StockCountRequest(null, true), USER))
            .hasMessage("Ya hay un conteo cíclico abierto: el Conteo #" + count.number() + ".");
        assertThat(cycleCountService.getPlan().openCountId()).isEqualTo(count.id());

        // Sold 5 without stock (−5); 3 are found: +8, a difference
        countService.saveLine(count.id(), honey.id(), new StockCountLineRequest(List.of(), new BigDecimal("3")), USER);
        countService.confirm(count.id(), USER);
        next();

        CycleCountPlanResponse after = cycleCountService.getPlan();
        assertThat(after.items()).extracting(CycleCountPlanResponse.Item::productId).containsExactly(honey.id());
        assertThat(after.items().getFirst().countedToday()).isTrue();
        assertThat(after.pending()).isZero();
        assertThat(after.openCountId()).isNull();
        assertThat(after.accuracy().countedProducts()).isEqualTo(1);
        assertThat(after.accuracy().exactProducts()).isZero();
        assertThat(after.accuracy().exactPercent()).isEqualByComparingTo("0");
        assertThat(after.accuracy().differenceValue()).isEqualByComparingTo("32.00");
        assertThatThrownBy(() -> countService.create(new StockCountRequest(null, true), USER))
            .hasMessage("Hoy no quedan productos para contar.");
        // Sal is still due and waits for another day
        assertThat(after.due()).isEqualTo(2);
        assertThat(salt.id()).isNotNull();
    }

    @Test
    @DisplayName("INV-17: lo que empieza a controlar stock hoy no cambia las clases, el cupo ni la lista del día")
    void startedTodayWaitsForTomorrow() {
        ProductResponse salt = product("SAL", "1.00", "2.00", 100);
        CycleCountPlanResponse before = cycleCountService.getPlan();
        // A product created (or counted for the first time) today controls its stock from now
        productService.createProduct(new ProductRequest("IT" + tag + "-NEW", "Nuevo " + tag, category, supplier, null,
            List.of(), new BigDecimal("1.00"), new BigDecimal("2.00"), ProductStatus.ACTIVO, SaleUnit.UNIT, null, null,
            null, null), USER);
        next();
        CycleCountPlanResponse after = cycleCountService.getPlan();
        assertThat(after.productsC()).isEqualTo(before.productsC()).isEqualTo(1);
        assertThat(after.dailyQuota()).isEqualTo(before.dailyQuota());
        assertThat(after.items()).extracting(CycleCountPlanResponse.Item::productId).containsExactly(salt.id());
    }

    @Test
    @DisplayName("INV-17: un conteo sin diferencias cuenta como exacto")
    void exactCount() {
        ProductResponse salt = product("SAL", "1.00", "2.00", 100);
        CycleCountPlanResponse plan = cycleCountService.getPlan();
        assertThat(plan.items()).extracting(CycleCountPlanResponse.Item::productId).containsExactly(salt.id());
        StockCountResponse count = countService.create(new StockCountRequest(null, true), USER);
        countService.saveLine(count.id(), salt.id(), new StockCountLineRequest(List.of(), BigDecimal.ZERO), USER);
        countService.confirm(count.id(), USER);
        next();
        CycleCountPlanResponse.Accuracy accuracy = cycleCountService.getPlan().accuracy();
        assertThat(accuracy.countedProducts()).isEqualTo(1);
        assertThat(accuracy.exactProducts()).isEqualTo(1);
        assertThat(accuracy.exactPercent()).isEqualByComparingTo("100.0");
        assertThat(accuracy.differenceValue()).isEqualByComparingTo("0.00");
    }
}
