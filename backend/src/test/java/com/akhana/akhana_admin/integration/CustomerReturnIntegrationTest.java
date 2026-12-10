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
 * INV-13 against PostgreSQL: a customer return at the POS takes cash out of Caja as «Devolución», subtracts from the
 * day's sales and brings the product back to sale or as waste. Everything runs in the transaction of the test.
 */
@SpringBootTest
@Transactional
class CustomerReturnIntegrationTest {

    private static final String USER = "it-customer-return";

    @Autowired private CashSessionService cashSessionService;
    @Autowired private CustomerReturnService customerReturnService;
    @Autowired private PurchaseService purchaseService;
    @Autowired private ProductService productService;
    @Autowired private ReportService reportService;
    @Autowired private FinancialTransactionService financialTransactionService;
    @Autowired private SaleService saleService;
    @Autowired private InventoryAnalysisService inventoryAnalysisService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    private String tag;
    private UUID category;
    private UUID supplier;
    private UUID cashAccount;
    private LocalDate day;

    @BeforeEach
    void setUp() {
        Integer open = jdbc.queryForObject("SELECT COUNT(*) FROM cash_sessions WHERE status = 'ABIERTA'", Integer.class);
        assertThat(open).as("La base ya tiene una caja abierta").isZero();
        CashTestDays.movePastSessionsAway(jdbc);
        day = StoreFormat.today(Clock.systemUTC()).minusDays(2);
        CashTestDays.seedClosedSession(jdbc, day.minusDays(1), "500.00", USER);
        cashSessionService.openSession(new OpenCashRequest(new BigDecimal("500.00"), "Carga", day, null, null), USER);
        tag = UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        category = jdbc.queryForObject("INSERT INTO categories (name, color, created_by) VALUES (?, '#000000', ?) RETURNING id",
            UUID.class, "IT dev " + tag, USER);
        supplier = jdbc.queryForObject("INSERT INTO suppliers (name, code, created_by) VALUES (?, ?, ?) RETURNING id",
            UUID.class, "IT Cliente " + tag, "ITC-" + tag, USER);
        cashAccount = jdbc.queryForObject("SELECT id FROM financial_accounts WHERE is_cash_account = TRUE", UUID.class);
        next();
    }

    private void next() {
        entityManager.flush();
        entityManager.clear();
    }

    // A product with 10 in stock at Bs 10
    private ProductResponse stockedProduct(String code, SaleUnit unit, String quantity) {
        ProductResponse product = productService.createProduct(new ProductRequest("IT" + tag + "-" + code, code + " " + tag,
            category, supplier, null, List.of(), new BigDecimal("10.00"), new BigDecimal("15.00"), ProductStatus.ACTIVO,
            unit, null, null, null, null), USER);
        next();
        purchaseService.registerPurchase(new PurchaseRequest(supplier, null, List.of(new PurchaseItemRequest(product.id(),
            new BigDecimal(quantity), new BigDecimal("10.00"), false, null)), BigDecimal.ZERO, null, false, null,
            DeliveryType.EN_TIENDA, DeliveryStatus.ENTREGADO, null, null), USER);
        next();
        return product;
    }

    private CustomerReturnResponse giveBack(UUID product, String quantity, String amount, boolean restock) {
        CustomerReturnResponse ret = customerReturnService.registerReturn(new CustomerReturnRequest(null, product,
            new BigDecimal(quantity), new BigDecimal(amount), restock, "Vino fallado"), USER);
        next();
        return ret;
    }

    private BigDecimal[] stock(UUID product) {
        return jdbc.queryForObject("SELECT quantity, stock_value, average_cost FROM product_stocks WHERE product_id = ?",
            (rs, i) -> new BigDecimal[]{rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3)}, product);
    }

    private List<Map<String, Object>> rows(UUID product) {
        return jdbc.queryForList("SELECT type, quantity, stock_value, reason, reference FROM stock_movements "
            + "WHERE product_id = ? ORDER BY seq", product);
    }

    private BigDecimal cashBalance() {
        return jdbc.queryForObject("SELECT current_balance FROM financial_accounts WHERE id = ?", BigDecimal.class, cashAccount);
    }

    private BigDecimal expectedCash() {
        return cashSessionService.getCurrentSession().expectedCash();
    }

    // ---------------------------------------------------------------------------------------------------------------

    @Test
    @DisplayName("INV-13: vuelve a la venta al promedio del momento; el dinero sale en efectivo de Caja como «Devolución»")
    void backToSale() {
        ProductResponse tea = stockedProduct("TEA", SaleUnit.UNIT, "10");
        BigDecimal cashBefore = cashBalance();
        BigDecimal expectedBefore = expectedCash();

        CustomerReturnResponse ret = giveBack(tea.id(), "2", "30.00", true);

        assertThat(ret.returnNumber()).startsWith("DEV-");
        assertThat(ret.operationDate()).isEqualTo(day);
        assertThat(ret.restock()).isTrue();
        BigDecimal[] s = stock(tea.id());
        assertThat(s[0]).isEqualByComparingTo("12");
        assertThat(s[1]).isEqualByComparingTo("120.00");
        Map<String, Object> last = rows(tea.id()).get(rows(tea.id()).size() - 1);
        assertThat(last.get("type")).isEqualTo("CUSTOMER_RETURN");
        assertThat((BigDecimal) last.get("stock_value")).isEqualByComparingTo("20.00");
        assertThat(last.get("reference")).isEqualTo(ret.returnNumber());

        assertThat(cashBalance()).isEqualByComparingTo(cashBefore.subtract(new BigDecimal("30.00")));
        assertThat(expectedCash()).isEqualByComparingTo(expectedBefore.subtract(new BigDecimal("30.00")));
        Map<String, Object> tx = jdbc.queryForMap("SELECT t.type, t.amount, t.cash_session_id, t.operation_date, c.name AS category "
            + "FROM financial_transactions t JOIN financial_categories c ON c.id = t.category_id WHERE t.customer_return_id = ?",
            ret.id());
        assertThat(tx.get("type")).isEqualTo("GASTO_MANUAL");
        assertThat(tx.get("category")).isEqualTo("Devolución");
        assertThat(tx.get("cash_session_id")).isEqualTo(ret.cashSessionId());
        assertThat(customerReturnService.getSessionReturns(ret.cashSessionId())).extracting(CustomerReturnResponse::id)
            .contains(ret.id());
    }

    @Test
    @DisplayName("INV-13 (D5): como merma, el kardex muestra lo que volvió y su salida por merma; el stock no cambia")
    void asWaste() {
        ProductResponse tea = stockedProduct("TEA", SaleUnit.UNIT, "10");

        CustomerReturnResponse ret = giveBack(tea.id(), "1", "15.00", false);

        BigDecimal[] s = stock(tea.id());
        assertThat(s[0]).isEqualByComparingTo("10");
        assertThat(s[1]).isEqualByComparingTo("100.00");
        List<Map<String, Object>> all = rows(tea.id());
        Map<String, Object> entry = all.get(all.size() - 2);
        Map<String, Object> waste = all.get(all.size() - 1);
        assertThat(entry.get("type")).isEqualTo("CUSTOMER_RETURN");
        assertThat(waste.get("type")).isEqualTo("ADJUSTMENT");
        assertThat(waste.get("reason")).isEqualTo("MERMA");
        assertThat((BigDecimal) waste.get("stock_value")).isEqualByComparingTo("-10.00");
        assertThat(waste.get("reference")).isEqualTo(ret.returnNumber());
    }

    @Test
    @DisplayName("INV-13, RG-03: se anula con motivo mientras su caja está abierta y revierte dinero y stock; no desde los gastos")
    void voidWhileTheSessionIsOpen() {
        ProductResponse tea = stockedProduct("TEA", SaleUnit.UNIT, "10");
        BigDecimal cashBefore = cashBalance();
        BigDecimal expectedBefore = expectedCash();
        CustomerReturnResponse ret = giveBack(tea.id(), "2", "30.00", true);

        UUID txId = jdbc.queryForObject("SELECT id FROM financial_transactions WHERE customer_return_id = ?", UUID.class, ret.id());
        assertThatThrownBy(() -> financialTransactionService.voidCashExpense(txId, new VoidFinancialTransactionRequest("x"), USER))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("El dinero de una devolución de cliente se anula desde el POS, anulando la devolución.");

        CustomerReturnResponse voided = customerReturnService.voidReturn(ret.id(), new VoidFinancialTransactionRequest("Me equivoqué"), USER);
        next();

        assertThat(voided.status()).isEqualTo(PurchasePaymentRecordStatus.ANULADO);
        assertThat(cashBalance()).isEqualByComparingTo(cashBefore);
        assertThat(expectedCash()).isEqualByComparingTo(expectedBefore);
        assertThat(stock(tea.id())[0]).isEqualByComparingTo("10");
        assertThat(stock(tea.id())[1]).isEqualByComparingTo("100.00");
        assertThat(rows(tea.id()).get(rows(tea.id()).size() - 1).get("type")).isEqualTo("CUSTOMER_RETURN_VOID");
        assertThatThrownBy(() -> customerReturnService.voidReturn(ret.id(), new VoidFinancialTransactionRequest("Otra vez"), USER))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("La devolución ya está anulada.");
    }

    @Test
    @DisplayName("INV-13: con la caja cerrada no se registra ni se anula")
    void needsTheOpenSession() {
        ProductResponse tea = stockedProduct("TEA", SaleUnit.UNIT, "10");
        CustomerReturnResponse ret = giveBack(tea.id(), "1", "15.00", true);
        cashSessionService.closeCurrentSession(new CloseCashRequest(expectedCash(), "Cierre", List.of(), null, null), USER);
        next();

        assertThatThrownBy(() -> giveBack(tea.id(), "1", "15.00", true))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("Abre la caja para registrar una devolución.");
        assertThatThrownBy(() -> customerReturnService.voidReturn(ret.id(), new VoidFinancialTransactionRequest("Tarde"), USER))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("La devolución es de una caja cerrada; no se puede anular.");
    }

    @Test
    @DisplayName("INV-13 con FIN-10: «Ventas por día» resta las devoluciones del día de su caja")
    void subtractsFromTheDaySales() {
        ProductResponse tea = stockedProduct("TEA", SaleUnit.UNIT, "10");
        BigDecimal netBefore = reportService.getSalesByDay(day, day).totals().netTotal();
        BigDecimal returnsBefore = reportService.getSalesByDay(day, day).totals().returnsTotal();

        giveBack(tea.id(), "1", "15.00", true);
        CustomerReturnResponse voided = giveBack(tea.id(), "1", "40.00", false);
        customerReturnService.voidReturn(voided.id(), new VoidFinancialTransactionRequest("Error"), USER);
        next();

        SalesByDayReportResponse.Row totals = reportService.getSalesByDay(day, day).totals();
        assertThat(totals.returnsTotal()).isEqualByComparingTo(returnsBefore.add(new BigDecimal("15.00")));
        assertThat(totals.netTotal()).isEqualByComparingTo(netBefore.subtract(new BigDecimal("15.00")));
        assertThat(totals.netTotal()).isEqualByComparingTo(totals.total().subtract(totals.returnsTotal()));
    }

    @Test
    @DisplayName("INV-13: por kilo admite 3 decimales; un producto especial no se devuelve aquí; el monto debe ser mayor a 0")
    void validations() {
        ProductResponse nuts = stockedProduct("NUT", SaleUnit.KILOGRAM, "2.000");
        giveBack(nuts.id(), "0.250", "12.50", true);
        assertThat(stock(nuts.id())[0]).isEqualByComparingTo("2.250");

        assertThatThrownBy(() -> giveBack(nuts.id(), "0.1", "0", true))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessage("El monto debe ser mayor a Bs 0.00.");
        UUID special = jdbc.queryForObject("INSERT INTO products (code, name, category_id, supplier_id, buy_price, sell_price, "
            + "fixed_profit, percentage_profit, created_by, special_type, stock_controlled) "
            + "VALUES (?, ?, ?, ?, 0, 1, 0, 0, ?, 'UNIDENTIFIED', FALSE) RETURNING id",
            UUID.class, "IT" + tag + "-SPC", "Sin identificar " + tag, category, supplier, USER);
        assertThatThrownBy(() -> giveBack(special, "1", "5.00", true))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageEndingWith("es un producto especial: su devolución no se registra aquí.");
    }

    @Test
    @DisplayName("INV-21 con INV-13: en los reportes de inventario, lo devuelto resta de lo vendido; anulada la devolución, vuelve")
    void returnsComeOffWhatWasSold() {
        ProductResponse tea = stockedProduct("TEA", SaleUnit.UNIT, "10");
        saleService.registerSale(new SaleDetailRequest(List.of(new SaleItemRequest(tea.id(), new BigDecimal("3"), null)),
            null, PaymentMethod.QR, null, null, null, null, null, null, null, null, false), USER);
        next();
        LocalDate today = StoreFormat.today(Clock.systemUTC());
        java.util.function.Supplier<InventoryReportResponse.Row> row = () -> inventoryAnalysisService
            .getReport(today.minusDays(3), today).products().stream().filter(r -> r.id().equals(tea.id())).findFirst()
            .orElseThrow();
        assertThat(row.get().soldQuantity()).isEqualByComparingTo("3");

        CustomerReturnResponse ret = giveBack(tea.id(), "1", "15.00", true);
        assertThat(row.get().soldQuantity()).isEqualByComparingTo("2");
        assertThat(row.get().soldCost()).isEqualByComparingTo("20.00");

        customerReturnService.voidReturn(ret.id(), new VoidFinancialTransactionRequest("Error"), USER);
        next();
        assertThat(row.get().soldQuantity()).isEqualByComparingTo("3");
    }
}
