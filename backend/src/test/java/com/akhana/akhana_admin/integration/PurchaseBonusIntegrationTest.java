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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * COM-28, INV-22 against PostgreSQL: bonus lines come free, stay out of the total, the balance and the shipping, and
 * enter the stock at cost 0 after what was paid. Everything runs in the transaction of the test, rolled back.
 */
@SpringBootTest
@Transactional
class PurchaseBonusIntegrationTest {

    private static final String USER = "it-bonus";

    @Autowired private CashSessionService cashSessionService;
    @Autowired private SaleService saleService;
    @Autowired private PurchaseService purchaseService;
    @Autowired private ProductService productService;
    @Autowired private com.akhana.akhana_admin.repository.ReplenishmentRepository replenishmentRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private String tag;
    private UUID category;
    private UUID supplier;
    private UUID cashAccount;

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
            UUID.class, "IT bonus " + tag, USER);
        supplier = jdbc.queryForObject("INSERT INTO suppliers (name, code, created_by) VALUES (?, ?, ?) RETURNING id",
            UUID.class, "IT Bonif " + tag, "ITB-" + tag, USER);
        cashAccount = jdbc.queryForObject("SELECT id FROM financial_accounts WHERE is_cash_account = TRUE", UUID.class);
        next();
    }

    private void next() {
        entityManager.flush();
        entityManager.clear();
    }

    private ProductResponse newProduct(String code, String cost, String price) {
        ProductResponse product = productService.createProduct(new ProductRequest("IT" + tag + "-" + code, code + " " + tag,
            category, supplier, null, List.of(), new BigDecimal(cost), new BigDecimal(price), ProductStatus.ACTIVO,
            SaleUnit.UNIT, null, null, null, null), USER);
        next();
        return product;
    }

    private PurchaseResponse purchase(DeliveryStatus status, String shipping, PurchaseItemRequest... lines) {
        BigDecimal ship = new BigDecimal(shipping);
        PurchaseResponse purchase = purchaseService.registerPurchase(new PurchaseRequest(supplier, null, List.of(lines), ship,
            ship.signum() > 0 ? cashAccount : null, false, null, DeliveryType.EN_TIENDA, status, null, null), USER);
        next();
        return purchase;
    }

    private static PurchaseItemRequest line(UUID product, String quantity, String cost) {
        return new PurchaseItemRequest(product, new BigDecimal(quantity), new BigDecimal(cost), false, null);
    }

    private static PurchaseItemRequest bonus(UUID product, String quantity) {
        return new PurchaseItemRequest(product, new BigDecimal(quantity), BigDecimal.ZERO, false, null, null, null, true);
    }

    // The same purchase as it is now, with its lines kept by id, plus the given new lines
    private PurchaseUpdateRequest edit(PurchaseResponse detail, String reason, List<PurchaseItemRequest> added) {
        List<PurchaseItemRequest> items = new ArrayList<>();
        detail.items().forEach(i -> items.add(new PurchaseItemRequest(i.productId(), i.quantity(), i.unitCost(), false, null,
            i.id(), i.presentationId(), i.bonus())));
        items.addAll(added);
        return new PurchaseUpdateRequest(supplier, detail.purchaseDate(), items, detail.shippingCost(), null, false, null,
            DeliveryType.EN_TIENDA, detail.deliveryStatus(), detail.deliveryDate(), reason);
    }

    private BigDecimal[] stock(UUID product) {
        return jdbc.queryForObject("SELECT quantity, stock_value, average_cost FROM product_stocks WHERE product_id = ?",
            (rs, i) -> new BigDecimal[]{rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3)}, product);
    }

    private List<Map<String, Object>> rows(UUID product) {
        return jdbc.queryForList("SELECT type, quantity, unit_cost, stock_value, purchase_item_id FROM stock_movements "
            + "WHERE product_id = ? ORDER BY seq", product);
    }

    // ---------------------------------------------------------------------------------------------------------------

    @Test
    @DisplayName("INV-22: 12 a Bs 10 + 1 bonificada dan 13 a Bs 9,23; el último costo y el precio del proveedor no cambian")
    void aBonusLowersTheAverage() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");

        PurchaseResponse p = purchase(DeliveryStatus.ENTREGADO, "0", line(tea.id(), "12", "10.00"), bonus(tea.id(), "1"));

        assertThat(p.itemsTotal()).isEqualByComparingTo("120.00");
        assertThat(p.balance()).isEqualByComparingTo("120.00");
        assertThat(p.items()).extracting(PurchaseItemResponse::bonus).containsExactlyInAnyOrder(false, true);
        PurchaseItemResponse free = p.items().stream().filter(PurchaseItemResponse::bonus).findFirst().orElseThrow();
        assertThat(free.unitCost()).isEqualByComparingTo("0.00");
        assertThat(free.subtotal()).isEqualByComparingTo("0.00");

        BigDecimal[] s = stock(tea.id());
        assertThat(s[0]).isEqualByComparingTo("13");
        assertThat(s[1]).isEqualByComparingTo("120.00");
        assertThat(s[2]).isEqualByComparingTo("9.2308");
        assertThat(rows(tea.id())).extracting(r -> r.get("type")).containsExactly("PURCHASE", "PURCHASE");
        assertThat((BigDecimal) rows(tea.id()).get(1).get("unit_cost")).isEqualByComparingTo("0");

        ProductResponse after = productService.getProductById(tea.id());
        assertThat(after.buyPrice()).as("último costo").isEqualByComparingTo("10.00");
        assertThat(after.lastPurchaseCost()).as("último precio del proveedor").isEqualByComparingTo("10.00");
        assertThat(after.cost()).as("lo que cuesta una línea ahora: el promedio").isEqualByComparingTo("9.23");
    }

    @Test
    @DisplayName("COM-28: la bonificación no recibe envío, sea del mismo producto o de otro; el envío va entero a lo pagado")
    void aBonusGetsNoShipping() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        ProductResponse gift = newProduct("GIFT", "4.00", "7.00");

        PurchaseResponse p = purchase(DeliveryStatus.ENTREGADO, "15.00", bonus(gift.id(), "2"), line(tea.id(), "12", "10.00"),
            bonus(tea.id(), "1"));

        assertThat(p.itemsTotal()).isEqualByComparingTo("120.00");
        assertThat(p.totalAmount()).isEqualByComparingTo("135.00");
        assertThat(stock(tea.id())[1]).as("12 × 10 + todo el envío").isEqualByComparingTo("135.00");
        assertThat(stock(tea.id())[0]).isEqualByComparingTo("13");
        assertThat(stock(gift.id())[0]).isEqualByComparingTo("2");
        assertThat(stock(gift.id())[1]).isEqualByComparingTo("0.00");
        assertThat(stock(gift.id())[2]).as("entra a costo 0 a un stock vacío").isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("COM-28: una bonificación no tiene costo ni actualiza el del producto, aunque se pida")
    void aBonusIsFree() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");

        assertThatThrownBy(() -> purchase(DeliveryStatus.ENTREGADO, "0",
            new PurchaseItemRequest(tea.id(), BigDecimal.ONE, new BigDecimal("5.00"), false, null, null, null, true)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("La bonificación de '" + tea.name() + "' no tiene costo: su costo unitario es Bs 0.00.");

        purchase(DeliveryStatus.ENTREGADO, "0",
            new PurchaseItemRequest(tea.id(), BigDecimal.ONE, BigDecimal.ZERO, true, new BigDecimal("99.00"), null, null, true));
        ProductResponse after = productService.getProductById(tea.id());
        assertThat(after.buyPrice()).isEqualByComparingTo("10.00");
        assertThat(after.sellPrice()).isEqualByComparingTo("15.00");
    }

    @Test
    @DisplayName("INV-22 (D3): lo pagado entra antes que lo bonificado, aunque el stock esté en negativo")
    void paidEntersBeforeTheBonus() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        SaleResponse sale = saleService.registerSale(new SaleDetailRequest(List.of(new SaleItemRequest(tea.id(),
            new BigDecimal("2"), null)), null, PaymentMethod.QR, null, null, null, null, null, null, null, null, true), USER);
        next();
        // INV-10 (D1): the sale says it went below the recorded stock, also when read again
        assertThat(sale.negativeStockConfirmed()).isTrue();
        assertThat(saleService.getSaleById(sale.id()).negativeStockConfirmed()).isTrue();
        assertThat(stock(tea.id())[1]).isEqualByComparingTo("-20.00");

        purchase(DeliveryStatus.ENTREGADO, "0", bonus(tea.id(), "1"), line(tea.id(), "12", "10.00"));

        // Paid first: -2 + 12 = 10 at Bs 10 (100), then the bonus: 11 worth 100. The other way round the bonus would
        // be lost: it would fix the average at 0 and the paid entry would fix it again at 10 (11 worth 110)
        BigDecimal[] s = stock(tea.id());
        assertThat(s[0]).isEqualByComparingTo("11");
        assertThat(s[1]).isEqualByComparingTo("100.00");
        assertThat(s[2]).isEqualByComparingTo("9.0909");
    }

    @Test
    @DisplayName("COM-11: lo que llegó de más sin cobrarse se agrega como bonificación al editar; no se cambia la marca de una línea")
    void anEditAddsABonus() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        PurchaseResponse p = purchase(DeliveryStatus.ENTREGADO, "0", line(tea.id(), "12", "10.00"));

        PurchaseResponse edited = purchaseService.updatePurchase(p.id(), edit(p, "Vino uno de regalo",
            List.of(bonus(tea.id(), "1"))), USER);
        next();

        assertThat(edited.itemsTotal()).isEqualByComparingTo("120.00");
        assertThat(edited.revisions().get(0).changes()).contains("Bonificación agregada: " + tea.name() + " × 1");
        assertThat(stock(tea.id())[0]).isEqualByComparingTo("13");
        assertThat(stock(tea.id())[1]).isEqualByComparingTo("120.00");

        PurchaseResponse current = purchaseService.getPurchaseById(p.id());
        List<PurchaseItemRequest> flipped = current.items().stream()
            .map(i -> new PurchaseItemRequest(i.productId(), i.quantity(), i.bonus() ? new BigDecimal("10.00") : i.unitCost(),
                false, null, i.id(), null, Boolean.FALSE))
            .toList();
        assertThatThrownBy(() -> purchaseService.updatePurchase(p.id(), new PurchaseUpdateRequest(supplier,
            current.purchaseDate(), flipped, BigDecimal.ZERO, null, false, null, DeliveryType.EN_TIENDA,
            DeliveryStatus.ENTREGADO, current.deliveryDate(), "Se cobró"), USER))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Una línea no pasa de pagada a bonificación ni al revés: quítala y agrega otra.");
    }

    @Test
    @DisplayName("COM-11 con INV-14: una línea pagada agregada al editar un pedido entregado entra al stock (antes no entraba)")
    void anAddedPaidLineEnters() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        ProductResponse nut = newProduct("NUT", "6.00", "9.00");
        PurchaseResponse p = purchase(DeliveryStatus.ENTREGADO, "0", line(tea.id(), "12", "10.00"));

        purchaseService.updatePurchase(p.id(), edit(p, "Llegó también nuez", List.of(line(nut.id(), "5", "6.00"))), USER);
        next();

        assertThat(stock(nut.id())[0]).isEqualByComparingTo("5");
        assertThat(stock(nut.id())[1]).isEqualByComparingTo("30.00");
        assertThat(stock(tea.id())[0]).isEqualByComparingTo("12");
    }

    @Test
    @DisplayName("INV-14 con INV-22: vuelto a Pendiente, el pedido saca también lo bonificado")
    void backToPendingTakesTheBonusOut() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        PurchaseResponse p = purchase(DeliveryStatus.ENTREGADO, "0", line(tea.id(), "12", "10.00"), bonus(tea.id(), "1"));

        purchaseService.updateDelivery(p.id(), new PurchaseDeliveryRequest(DeliveryType.EN_TIENDA, DeliveryStatus.PENDIENTE,
            null), USER);
        next();

        BigDecimal[] s = stock(tea.id());
        assertThat(s[0]).isEqualByComparingTo("0");
        assertThat(s[1]).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("INV-19 con COM-28: «Para pedir» toma el empaque de la última compra pagada, no el de la bonificación")
    void reorderIgnoresTheBonusPackage() {
        ProductResponse bar = productService.createProduct(new ProductRequest("IT" + tag + "-BAR", "BAR " + tag, category,
            supplier, null, List.of(), new BigDecimal("2.00"), new BigDecimal("4.00"), ProductStatus.ACTIVO, SaleUnit.UNIT,
            List.of(new ProductPresentationRequest(null, "Caja ×12", new BigDecimal("12"), new BigDecimal("44.00"), true)),
            null, null, null), USER);
        next();
        UUID box = productService.getProductById(bar.id()).presentations().get(0).id();

        purchase(DeliveryStatus.ENTREGADO, "0",
            new PurchaseItemRequest(bar.id(), new BigDecimal("2"), new BigDecimal("24.00"), false, null, null, box),
            bonus(bar.id(), "1"));

        Map<UUID, UUID> packages = new java.util.HashMap<>();
        replenishmentRepository.lastPurchasePackages().forEach(row -> packages.put((UUID) row[0], (UUID) row[1]));
        assertThat(packages.get(bar.id())).isEqualTo(box);
    }
}
