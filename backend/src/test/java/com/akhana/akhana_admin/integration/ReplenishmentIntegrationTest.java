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
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Reposición (trabajo 4): the suggested minimum (INV-04) and Para pedir with its purchase and message (INV-19), against
 * PostgreSQL. Everything runs in the transaction of the test, rolled back; the sales are of the open session's day.
 */
@SpringBootTest
@Transactional
class ReplenishmentIntegrationTest {

    private static final String USER = "it-reorder";

    @Autowired private CashSessionService cashSessionService;
    @Autowired private SaleService saleService;
    @Autowired private PurchaseService purchaseService;
    @Autowired private ProductService productService;
    @Autowired private InventoryService inventoryService;
    @Autowired private ReplenishmentService replenishmentService;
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
            UUID.class, "IT reorder " + tag, USER);
        supplier = jdbc.queryForObject("INSERT INTO suppliers (name, code, phone, created_by) VALUES (?, ?, ?, ?) RETURNING id",
            UUID.class, "IT Natuser " + tag, "ITR-" + tag, "7123-4567", USER);
        // The parameters as the migration leaves them, whatever another test changed
        jdbc.update("UPDATE inventory_settings SET sales_window_days = 60, safety_days = 7, default_lead_days = 7, "
            + "order_cover_days = 14");
        next();
    }

    private void next() {
        entityManager.flush();
        entityManager.clear();
    }

    // ---------------------------------------------------------------------------------------------------------------

    /** A product of the V2 created long ago, so its daily sale divides by the whole window. */
    private ProductResponse product(String code, String cost, String price, List<ProductPresentationRequest> packages) {
        ProductResponse product = productService.createProduct(new ProductRequest("IT" + tag + "-" + code,
            code + " " + tag, category, supplier, null, List.of(), new BigDecimal(cost), new BigDecimal(price),
            ProductStatus.ACTIVO, SaleUnit.UNIT, packages, null, null, null), USER);
        // The product reaches the database first, so the update finds it
        next();
        jdbc.update("UPDATE products SET created_at = now() - interval '200 days' WHERE id = ?", product.id());
        next();
        return productService.getProductById(product.id());
    }

    private static ProductPresentationRequest box(String name, String quantity) {
        return new ProductPresentationRequest(null, name, new BigDecimal(quantity), null, true, false, null);
    }

    /** A purchase made :daysAgo days ago and delivered :leadDays days later, so the supplier takes leadDays. */
    private void delivered(int daysAgo, int leadDays, PurchaseItemRequest... lines) {
        LocalDate ordered = today.minusDays(daysAgo);
        purchaseService.registerPurchase(new PurchaseRequest(supplier, ordered, List.of(lines), BigDecimal.ZERO, null,
            false, null, DeliveryType.EN_TIENDA, DeliveryStatus.ENTREGADO, ordered.plusDays(leadDays), null), USER);
        next();
    }

    private static PurchaseItemRequest line(UUID product, String quantity, String cost, UUID presentationId) {
        return new PurchaseItemRequest(product, new BigDecimal(quantity), new BigDecimal(cost), false, null, null,
            presentationId);
    }

    private void sell(UUID product, String quantity) {
        saleService.registerSale(new SaleDetailRequest(
            List.of(new SaleItemRequest(product, new BigDecimal(quantity), null)), null, PaymentMethod.QR, null, null, null,
            null, null, null, null, null, true), USER);
        next();
    }

    private StockItemResponse stockRow(UUID product) {
        return inventoryService.getStock(category).stream().filter(s -> s.productId().equals(product)).findFirst()
            .orElseThrow();
    }

    private ReorderResponse.Row reorderRow(UUID product) {
        return replenishmentService.getReorder().suppliers().stream().flatMap(g -> g.rows().stream())
            .filter(r -> r.productId().equals(product)).findFirst().orElse(null);
    }

    private ReorderResponse.SupplierGroup group() {
        return replenishmentService.getReorder().suppliers().stream().filter(g -> supplier.equals(g.supplierId()))
            .findFirst().orElseThrow();
    }

    // ---------------------------------------------------------------------------------------------------------------

    @Test
    @DisplayName("INV-04: 30 vendidas en 60 días (0,5 por día) con un proveedor que tarda 3 días: mínimo 0,5 × (3 + 7) = 5")
    void suggestedMinimum() {
        ProductResponse tea = product("TEA", "2.00", "4.00", null);
        delivered(5, 3, line(tea.id(), "40", "2.00", null));
        sell(tea.id(), "30");

        StockItemResponse row = stockRow(tea.id());
        assertThat(row.quantity()).isEqualByComparingTo("10");
        assertThat(row.minimum()).isEqualByComparingTo("5");
        assertThat(row.suggestedMinimum()).isEqualByComparingTo("5");
        assertThat(row.manualMinimum()).isFalse();
        // 10 in stock is not under 5: nothing to order
        assertThat(reorderRow(tea.id())).isNull();
    }

    @Test
    @DisplayName("INV-04: multiplica antes de dividir (40 en 60 días por 15 días = 10, no 11) y redondea hacia arriba a la unidad")
    void minimumRoundsUpOnlyWhatIsMissing() {
        ProductResponse mate = product("MATE", "2.00", "4.00", null);
        delivered(9, 8, line(mate.id(), "50", "2.00", null));
        sell(mate.id(), "40");
        assertThat(stockRow(mate.id()).minimum()).isEqualByComparingTo("10");

        ProductResponse chai = product("CHAI", "2.00", "4.00", null);
        sell(chai.id(), "1");
        // 1 in 60 days for 15 days is 0.25: at least one unit
        assertThat(stockRow(chai.id()).minimum()).isEqualByComparingTo("1");
    }

    @Test
    @DisplayName("INV-04: sin pedidos entregados el proveedor tarda los días por defecto; cambiar los parámetros recalcula, con quién y cuándo")
    void defaultLeadAndSettings() {
        ProductResponse tea = product("TEA", "2.00", "4.00", null);
        sell(tea.id(), "30");
        // 0.5 a day × (7 by default + 7) = 7
        assertThat(stockRow(tea.id()).minimum()).isEqualByComparingTo("7");
        assertThat(group().leadMeasured()).isFalse();
        assertThat(group().leadDays()).isEqualTo(7);

        InventorySettingsResponse settings = replenishmentService.updateSettings(new InventorySettingsRequest(30, 3, 2, 14), USER);
        next();
        assertThat(settings.updatedBy()).isEqualTo(USER);
        assertThat(settings.updatedAt()).isNotNull();
        // 30 in 30 days = 1 a day × (2 + 3) = 5
        assertThat(stockRow(tea.id()).minimum()).isEqualByComparingTo("5");
        assertThat(replenishmentService.getSettings().salesWindowDays()).isEqualTo(30);
    }

    @Test
    @DisplayName("INV-04: el mínimo a mano manda; quitarlo vuelve al sugerido; cada cambio queda con quién y cuándo")
    void minimumByHand() {
        ProductResponse tea = product("TEA", "2.00", "4.00", null);
        delivered(5, 3, line(tea.id(), "40", "2.00", null));
        sell(tea.id(), "30");

        StockMinimumResponse fixed = replenishmentService.setMinimum(tea.id(), new StockMinimumRequest(new BigDecimal("12")), USER);
        next();
        assertThat(fixed.minimum()).isEqualByComparingTo("12");
        assertThat(fixed.suggestedMinimum()).isEqualByComparingTo("5");
        assertThat(fixed.changedBy()).isEqualTo(USER);
        assertThat(stockRow(tea.id()).manualMinimum()).isTrue();
        // 10 in stock is now under 12: (12 + 0.5 × 14) − 10 = 9
        assertThat(reorderRow(tea.id()).quantity()).isEqualByComparingTo("9");

        replenishmentService.setMinimum(tea.id(), new StockMinimumRequest(null), USER);
        next();
        StockItemResponse back = stockRow(tea.id());
        assertThat(back.minimum()).isEqualByComparingTo("5");
        assertThat(back.manualMinimum()).isFalse();
        // RG-01: both changes stay
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_minimum_changes WHERE product_id = ?", Integer.class,
            tea.id())).isEqualTo(2);

        assertThatThrownBy(() -> replenishmentService.setMinimum(tea.id(), new StockMinimumRequest(new BigDecimal("2.5")), USER))
            .hasMessage("El mínimo de '" + tea.name() + "' debe ser entero: se vende por unidad.");
        assertThatThrownBy(() -> replenishmentService.setMinimum(tea.id(), new StockMinimumRequest(new BigDecimal("-1")), USER))
            .hasMessage("El mínimo no puede ser negativo.");
    }

    @Test
    @DisplayName("INV-19: bajo el mínimo contando lo que está por llegar; lo sugerido sube al empaque de la última compra (10 → 1 Caja ×12)")
    void reorderByPackage() {
        ProductResponse bar = product("BAR", "2.00", "4.00", List.of(box("Caja ×12", "12")));
        UUID caja = bar.presentations().getFirst().id();
        delivered(5, 3, line(bar.id(), "3", "24.00", caja));
        sell(bar.id(), "30");
        inventoryService.adjust(bar.id(), new StockAdjustmentRequest(StockAdjustmentReason.MERMA, new BigDecimal("4"), null), USER);
        next();

        ReorderResponse.Row row = reorderRow(bar.id());
        assertThat(row).isNotNull();
        assertThat(row.stock()).isEqualByComparingTo("2");
        assertThat(row.minimum()).isEqualByComparingTo("5");
        assertThat(row.dailySales()).isEqualByComparingTo("0.5");
        // (5 + 0.5 × 14) − 2 = 10, up to the box of its last purchase: 1 Caja ×12 = 12
        assertThat(row.orderPackage().name()).isEqualTo("Caja ×12");
        assertThat(row.packageQuantity()).isEqualByComparingTo("1");
        assertThat(row.quantity()).isEqualByComparingTo("12");
        assertThat(row.unitCost()).isEqualByComparingTo("24.00");
        assertThat(row.estimatedSubtotal()).isEqualByComparingTo("24.00");
        ReorderResponse.SupplierGroup group = group();
        assertThat(group.leadDays()).isEqualTo(3);
        assertThat(group.leadMeasured()).isTrue();
        assertThat(group.whatsappPhone()).isEqualTo("59171234567");

        // A pending purchase of one box is on its way: 2 + 12 is not under 5
        purchaseService.registerPurchase(new PurchaseRequest(supplier, null, List.of(line(bar.id(), "1", "24.00", caja)),
            BigDecimal.ZERO, null, false, null, DeliveryType.EN_TIENDA, DeliveryStatus.PENDIENTE, null, null), USER);
        next();
        assertThat(reorderRow(bar.id())).isNull();
    }

    @Test
    @DisplayName("INV-19: armar el pedido: pendiente, con costo por confirmar, sin duplicarse al reintentar, y el texto con el enlace de WhatsApp")
    void orderFromSupplier() {
        ProductResponse bar = product("BAR", "2.00", "4.00", List.of(box("Caja ×12", "12")));
        UUID caja = bar.presentations().getFirst().id();
        ProductResponse tea = product("TEA", "2.50", "4.00", null);
        UUID requestId = UUID.randomUUID();
        ReorderPurchaseRequest request = new ReorderPurchaseRequest(supplier, requestId, List.of(
            new ReorderPurchaseRequest.Line(bar.id(), caja, new BigDecimal("2")),
            new ReorderPurchaseRequest.Line(tea.id(), null, new BigDecimal("5"))));

        ReorderPurchaseResponse order = replenishmentService.orderFromSupplier(request, USER);
        next();
        Map<String, Object> saved = jdbc.queryForMap("SELECT delivery_status, cost_to_confirm, comment, items_total "
            + "FROM purchases WHERE id = ?", order.purchaseId());
        assertThat(saved.get("delivery_status")).isEqualTo("PENDIENTE");
        assertThat(saved.get("cost_to_confirm")).isEqualTo(true);
        assertThat(saved.get("comment")).isEqualTo("Armado desde Para pedir.");
        // 2 boxes × 12 × 2.00 + 5 × 2.50, the costs of the system
        assertThat((BigDecimal) saved.get("items_total")).isEqualByComparingTo("60.50");
        assertThat(order.message()).isEqualTo("Hola, te escribo de Akhana. Quisiera hacer este pedido:\n"
            + "- " + bar.name() + ": 2 Caja ×12\n- " + tea.name() + ": 5 unidades\nGracias.");
        assertThat(order.whatsappUrl()).startsWith("https://wa.me/59171234567?text=Hola%2C%20te%20escribo");
        // What was ordered is on its way
        assertThat(stockRow(bar.id()).incoming()).isEqualByComparingTo("24");

        // COM-27: the same request again gets the same purchase
        ReorderPurchaseResponse again = replenishmentService.orderFromSupplier(request, USER);
        assertThat(again.purchaseId()).isEqualTo(order.purchaseId());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM purchases WHERE client_request_id = ?", Integer.class,
            requestId)).isEqualTo(1);

        // Without a cell phone the message is copied: no link
        jdbc.update("UPDATE suppliers SET phone = '2-2441234' WHERE id = ?", supplier);
        next();
        ReorderPurchaseResponse landline = replenishmentService.orderFromSupplier(new ReorderPurchaseRequest(supplier,
            UUID.randomUUID(), List.of(new ReorderPurchaseRequest.Line(tea.id(), null, new BigDecimal("1")))), USER);
        assertThat(landline.whatsappUrl()).isNull();
        assertThat(landline.message()).contains("- " + tea.name() + ": 1 unidad\n");
    }

    @Test
    @DisplayName("INV-19: un producto inactivo no se pide: ni Para pedir lo lista ni Existencias lo marca bajo el mínimo")
    void inactiveIsNotOrdered() {
        ProductResponse tea = product("TEA", "2.00", "4.00", null);
        sell(tea.id(), "30");
        assertThat(stockRow(tea.id()).belowMinimum()).isTrue();
        assertThat(reorderRow(tea.id())).isNotNull();

        jdbc.update("UPDATE products SET status = 'INACTIVO' WHERE id = ?", tea.id());
        next();
        StockItemResponse row = stockRow(tea.id());
        assertThat(row.minimum()).isEqualByComparingTo("7");
        assertThat(row.belowMinimum()).isFalse();
        assertThat(reorderRow(tea.id())).isNull();
    }

    @Test
    @DisplayName("INV-19: un producto de otro proveedor no entra en el pedido")
    void orderRejectsOtherSupplier() {
        ProductResponse tea = product("TEA", "2.50", "4.00", null);
        UUID other = jdbc.queryForObject("INSERT INTO suppliers (name, code, created_by) VALUES (?, ?, ?) RETURNING id",
            UUID.class, "IT Otro " + tag, "ITO-" + tag, USER);
        assertThatThrownBy(() -> replenishmentService.orderFromSupplier(new ReorderPurchaseRequest(other, null,
            List.of(new ReorderPurchaseRequest.Line(tea.id(), null, BigDecimal.ONE))), USER))
            .hasMessage("'" + tea.name() + "' es de otro proveedor.");
    }
}
