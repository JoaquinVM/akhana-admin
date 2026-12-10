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
 * INV-16 against PostgreSQL: a return to the supplier leaves the stock at the cost of its line, lowers the balance and
 * settles what was already paid as a credit or as money. Everything runs in the transaction of the test, rolled back.
 */
@SpringBootTest
@Transactional
class SupplierReturnIntegrationTest {

    private static final String USER = "it-supplier-return";

    @Autowired private CashSessionService cashSessionService;
    @Autowired private PurchaseService purchaseService;
    @Autowired private SupplierReturnService supplierReturnService;
    @Autowired private ProductService productService;
    @Autowired private FinancialTransactionService financialTransactionService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private String tag;
    private UUID category;
    private UUID supplier;
    private UUID cashAccount;
    private UUID bank;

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
            UUID.class, "IT ret " + tag, USER);
        supplier = jdbc.queryForObject("INSERT INTO suppliers (name, code, created_by) VALUES (?, ?, ?) RETURNING id",
            UUID.class, "IT Devol " + tag, "ITD-" + tag, USER);
        cashAccount = jdbc.queryForObject("SELECT id FROM financial_accounts WHERE is_cash_account = TRUE", UUID.class);
        bank = jdbc.queryForObject("INSERT INTO financial_accounts (name, initial_balance, current_balance, created_by) "
            + "VALUES (?, 0, 1000, ?) RETURNING id", UUID.class, "IT Banco " + tag, USER);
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

    private PurchaseResponse purchase(String shipping, PurchasePaymentRequest payment, PurchaseItemRequest... lines) {
        BigDecimal ship = new BigDecimal(shipping);
        PurchaseResponse purchase = purchaseService.registerPurchase(new PurchaseRequest(supplier, null, List.of(lines), ship,
            ship.signum() > 0 ? bank : null, false, null, DeliveryType.EN_TIENDA, DeliveryStatus.ENTREGADO, null, payment), USER);
        next();
        return purchase;
    }

    private static PurchaseItemRequest line(UUID product, String quantity, String cost) {
        return new PurchaseItemRequest(product, new BigDecimal(quantity), new BigDecimal(cost), false, null);
    }

    private PurchasePaymentRequest paidFromBank(String amount) {
        return new PurchasePaymentRequest(bank, null, new BigDecimal(amount), null);
    }

    private UUID lineOf(PurchaseResponse purchase, UUID product) {
        return purchase.items().stream().filter(i -> i.productId().equals(product) && !i.bonus()).findFirst().orElseThrow().id();
    }

    private PurchaseResponse giveBack(PurchaseResponse purchase, UUID product, String quantity,
                                      SupplierReturnRequest.Excess excess, UUID account) {
        PurchaseResponse after = supplierReturnService.registerReturn(purchase.id(), new SupplierReturnRequest(null,
            List.of(new SupplierReturnRequest.Line(lineOf(purchase, product), new BigDecimal(quantity))), excess, account,
            "Vencidos"), USER);
        next();
        return after;
    }

    private BigDecimal[] stock(UUID product) {
        return jdbc.queryForObject("SELECT quantity, stock_value, average_cost FROM product_stocks WHERE product_id = ?",
            (rs, i) -> new BigDecimal[]{rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3)}, product);
    }

    private List<Map<String, Object>> rows(UUID product) {
        return jdbc.queryForList("SELECT type, quantity, stock_value, reference FROM stock_movements WHERE product_id = ? "
            + "ORDER BY seq", product);
    }

    private BigDecimal balanceOf(UUID account) {
        return jdbc.queryForObject("SELECT current_balance FROM financial_accounts WHERE id = ?", BigDecimal.class, account);
    }

    // ---------------------------------------------------------------------------------------------------------------

    @Test
    @DisplayName("INV-16: sin pagar, la devolución baja el saldo y sale del stock al costo de su línea, con su envío")
    void unpaidLowersTheBalance() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        ProductResponse nut = newProduct("NUT", "20.00", "30.00");
        PurchaseResponse p = purchase("15.00", null, line(tea.id(), "10", "10.00"), line(nut.id(), "5", "10.00"));
        // Shipping 15 by value: tea 10.00 (10 at 11.00), nut 5.00 (5 at 11.00)
        assertThat(stock(tea.id())[1]).isEqualByComparingTo("110.00");

        PurchaseResponse after = giveBack(p, tea.id(), "4", null, null);

        assertThat(after.returnedAmount()).isEqualByComparingTo("40.00");
        assertThat(after.balance()).isEqualByComparingTo("110.00");
        assertThat(after.paymentStatus()).isEqualTo(PurchasePaymentStatus.POR_PAGAR);
        assertThat(after.returns()).hasSize(1);
        SupplierReturnResponse ret = after.returns().get(0);
        assertThat(ret.returnNumber()).startsWith("DVP-");
        assertThat(ret.amount()).isEqualByComparingTo("40.00");
        assertThat(ret.balanceAmount()).isEqualByComparingTo("40.00");
        assertThat(ret.creditAmount()).isEqualByComparingTo("0.00");
        assertThat(after.items().stream().filter(i -> i.productId().equals(tea.id())).findFirst().orElseThrow()
            .returnedQuantity()).isEqualByComparingTo("4");

        // D6: out at the cost its line entered with, Bs 11.00 with the shipping
        BigDecimal[] s = stock(tea.id());
        assertThat(s[0]).isEqualByComparingTo("6");
        assertThat(s[1]).isEqualByComparingTo("66.00");
        Map<String, Object> last = rows(tea.id()).get(rows(tea.id()).size() - 1);
        assertThat(last.get("type")).isEqualTo("SUPPLIER_RETURN");
        assertThat((BigDecimal) last.get("stock_value")).isEqualByComparingTo("-44.00");
        assertThat(last.get("reference")).isEqualTo(ret.returnNumber());

        assertThat(purchaseService.getPayables(supplier).totalBalance()).isEqualByComparingTo("110.00");
    }

    @Test
    @DisplayName("INV-16: no se devuelve más de lo que llegó menos lo ya devuelto; las partes suman la línea exacta")
    void partialReturnsAddUpToTheLine() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        PurchaseResponse p = purchase("0", null, line(tea.id(), "3", "33.33"));
        assertThat(p.itemsTotal()).isEqualByComparingTo("99.99");

        giveBack(p, tea.id(), "1", null, null);
        giveBack(p, tea.id(), "1", null, null);
        assertThatThrownBy(() -> giveBack(p, tea.id(), "2", null, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("De '" + tea.name() + "' quedan 1 por devolver en este pedido.");
        PurchaseResponse after = giveBack(p, tea.id(), "1", null, null);

        assertThat(after.returnedAmount()).isEqualByComparingTo("99.99");
        assertThat(after.balance()).isEqualByComparingTo("0.00");
        assertThat(stock(tea.id())[0]).isEqualByComparingTo("0");
        assertThat(stock(tea.id())[1]).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("INV-16 (D8): pagado, lo devuelto queda a favor y el próximo pedido a ese proveedor lo toma como pago «Saldo a favor»")
    void paidLeavesACreditForTheNextPurchase() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        PurchaseResponse p = purchase("0", paidFromBank("120.00"), line(tea.id(), "12", "10.00"));

        assertThatThrownBy(() -> giveBack(p, tea.id(), "2", null, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Lo devuelto pasa en Bs 20.00 lo que falta pagar del pedido: elige saldo a favor o dinero devuelto.");
        PurchaseResponse after = giveBack(p, tea.id(), "2", SupplierReturnRequest.Excess.CREDIT, null);
        assertThat(after.returns().get(0).creditAmount()).isEqualByComparingTo("20.00");
        assertThat(after.balance()).isEqualByComparingTo("0.00");
        assertThat(supplierReturnService.getCredit(supplier).credit()).isEqualByComparingTo("20.00");

        PurchaseResponse nextOne = purchase("0", null, line(tea.id(), "5", "10.00"));
        assertThat(nextOne.paidAmount()).isEqualByComparingTo("20.00");
        assertThat(nextOne.balance()).isEqualByComparingTo("30.00");
        assertThat(nextOne.payments()).singleElement().satisfies(pay -> {
            assertThat(pay.supplierCredit()).isTrue();
            assertThat(pay.accountId()).isNull();
            assertThat(pay.financialTransactionId()).isNull();
        });
        assertThat(supplierReturnService.getCredit(supplier).credit()).isEqualByComparingTo("0.00");

        // C9: the credit is in use: the return is not voided until that payment is
        UUID returnId = after.returns().get(0).id();
        assertThatThrownBy(() -> supplierReturnService.voidReturn(p.id(), returnId, new VoidPurchaseRequest("Error"), USER))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("ya se usó en otro pedido");
        purchaseService.voidPayment(nextOne.id(), nextOne.payments().get(0).id(), new VoidPurchaseRequest("Se devuelve"), USER);
        next();
        assertThat(supplierReturnService.getCredit(supplier).credit()).isEqualByComparingTo("20.00");
        PurchaseResponse voided = supplierReturnService.voidReturn(p.id(), returnId, new VoidPurchaseRequest("Error"), USER);
        next();
        assertThat(voided.returnedAmount()).isEqualByComparingTo("0.00");
        assertThat(supplierReturnService.getCredit(supplier).credit()).isEqualByComparingTo("0.00");
        assertThat(stock(tea.id())[0]).as("12 + 5 vuelven a estar").isEqualByComparingTo("17");
    }

    @Test
    @DisplayName("INV-16 (D7): pagado, el dinero devuelto entra como ingreso «Devolución de proveedor» en una cuenta que no es Caja")
    void paidRefundsIntoAnAccount() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        PurchaseResponse p = purchase("0", paidFromBank("70.00"), line(tea.id(), "12", "10.00"));
        BigDecimal before = balanceOf(bank);

        assertThatThrownBy(() -> giveBack(p, tea.id(), "6", SupplierReturnRequest.Excess.REFUND, cashAccount))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("El dinero devuelto no entra a Caja: elige otra cuenta.");
        PurchaseResponse after = giveBack(p, tea.id(), "6", SupplierReturnRequest.Excess.REFUND, bank);

        // 60 returned: 50 still owed, 10 already paid comes back as money
        SupplierReturnResponse ret = after.returns().get(0);
        assertThat(ret.balanceAmount()).isEqualByComparingTo("50.00");
        assertThat(ret.refundAmount()).isEqualByComparingTo("10.00");
        assertThat(ret.refundAccountName()).isEqualTo("IT Banco " + tag);
        assertThat(after.balance()).isEqualByComparingTo("0.00");
        assertThat(after.paymentStatus()).isEqualTo(PurchasePaymentStatus.PAGADO);
        assertThat(balanceOf(bank)).isEqualByComparingTo(before.add(new BigDecimal("10.00")));
        Map<String, Object> tx = jdbc.queryForMap("SELECT t.type, t.amount, c.name AS category, t.purchase_id "
            + "FROM financial_transactions t JOIN financial_categories c ON c.id = t.category_id WHERE t.supplier_return_id = ?",
            ret.id());
        assertThat(tx.get("type")).isEqualTo("INGRESO_MANUAL");
        assertThat(tx.get("category")).isEqualTo("Devolución de proveedor");
        assertThat(tx.get("purchase_id")).as("no es un pago ni el envío del pedido").isNull();

        // Its money is voided only with the return
        UUID txId = jdbc.queryForObject("SELECT id FROM financial_transactions WHERE supplier_return_id = ?", UUID.class, ret.id());
        assertThatThrownBy(() -> financialTransactionService.voidTransaction(txId,
            new com.akhana.akhana_admin.dto.VoidFinancialTransactionRequest("x"), USER))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("El dinero que devolvió el proveedor se anula desde Compras, anulando la devolución.");

        supplierReturnService.voidReturn(p.id(), ret.id(), new VoidPurchaseRequest("Se equivocó"), USER);
        next();
        assertThat(balanceOf(bank)).isEqualByComparingTo(before);
        assertThat(purchaseService.getPurchaseById(p.id()).balance()).isEqualByComparingTo("50.00");
        assertThat(stock(tea.id())[0]).isEqualByComparingTo("12");
        assertThat(rows(tea.id()).get(rows(tea.id()).size() - 1).get("type")).isEqualTo("SUPPLIER_RETURN_VOID");
    }

    @Test
    @DisplayName("INV-16 (C9): con devoluciones activas el pedido no se anula, no vuelve a pendiente y su línea no baja de lo devuelto")
    void activeReturnsProtectThePurchase() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        PurchaseResponse p = purchase("0", null, line(tea.id(), "12", "10.00"));
        PurchaseResponse after = giveBack(p, tea.id(), "5", null, null);

        assertThatThrownBy(() -> purchaseService.voidPurchase(p.id(), new VoidPurchaseRequest("Ya no"), USER))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("El pedido tiene devoluciones al proveedor; anúlalas primero.");
        assertThatThrownBy(() -> purchaseService.updateDelivery(p.id(), new PurchaseDeliveryRequest(DeliveryType.EN_TIENDA,
            DeliveryStatus.PENDIENTE, null), USER))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("El pedido tiene devoluciones al proveedor: no vuelve a pendiente; anúlalas primero.");
        UUID lineId = lineOf(after, tea.id());
        assertThatThrownBy(() -> purchaseService.updatePurchase(p.id(), new PurchaseUpdateRequest(supplier, after.purchaseDate(),
            List.of(new PurchaseItemRequest(tea.id(), new BigDecimal("4"), new BigDecimal("10.00"), false, null, lineId)),
            BigDecimal.ZERO, null, false, null, DeliveryType.EN_TIENDA, DeliveryStatus.ENTREGADO, after.deliveryDate(),
            "Llegaron menos"), USER))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("La línea de '" + tea.name() + "' no puede quedar con menos de lo devuelto al proveedor (5).");

        purchaseService.updatePurchase(p.id(), new PurchaseUpdateRequest(supplier, after.purchaseDate(),
            List.of(new PurchaseItemRequest(tea.id(), new BigDecimal("10"), new BigDecimal("10.00"), false, null, lineId)),
            BigDecimal.ZERO, null, false, null, DeliveryType.EN_TIENDA, DeliveryStatus.ENTREGADO, after.deliveryDate(),
            "Llegaron 10"), USER);
        next();
        PurchaseResponse edited = purchaseService.getPurchaseById(p.id());
        assertThat(edited.itemsTotal()).isEqualByComparingTo("100.00");
        assertThat(edited.balance()).as("100 menos los 50 devueltos").isEqualByComparingTo("50.00");
        assertThat(stock(tea.id())[0]).isEqualByComparingTo("5");
    }

    @Test
    @DisplayName("INV-16: solo de un pedido entregado")
    void onlyFromADeliveredPurchase() {
        ProductResponse tea = newProduct("TEA", "10.00", "15.00");
        PurchaseResponse pending = purchaseService.registerPurchase(new PurchaseRequest(supplier, null,
            List.of(line(tea.id(), "12", "10.00")), BigDecimal.ZERO, null, false, null, DeliveryType.EN_TIENDA,
            DeliveryStatus.PENDIENTE, null, null), USER);
        next();
        assertThatThrownBy(() -> giveBack(pending, tea.id(), "1", null, null))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("Solo se devuelve al proveedor lo que ya llegó: el pedido está pendiente.");
    }
}
