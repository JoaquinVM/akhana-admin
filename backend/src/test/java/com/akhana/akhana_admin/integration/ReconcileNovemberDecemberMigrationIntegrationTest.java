package com.akhana.akhana_admin.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The one-time reconciliation of November and December 2026 (V34_1, specs/migration.md). Flyway already ran it on
 * this database, where it changed nothing, so each test seeds the rows as they are in production on 07/12/2026 and
 * runs the SQL again inside the test transaction, which is rolled back at the end.
 */
@SpringBootTest
@Transactional
class ReconcileNovemberDecemberMigrationIntegrationTest {

    private static final String FIX = "db/migration/V34_1__reconcile_november_december.sql";
    private static final String[] PURCHASES = {"PED-000074", "PED-000070", "PED-000080", "PED-000060", "PED-000077",
        "PED-000076", "PED-000081", "PED-000061", "PED-000054", "PED-000062", "PED-000020", "PED-000027", "PED-000035",
        "PED-000067", "PED-000068", "PED-000069", "PED-000088", "PED-H00003"};
    private static final String[] AMOUNTS = {"658.00", "372.00", "551.00", "1394.50", "500.00", "372.00", "847.45",
        "460.00", "3585.00", "1350.00", "2587.50", "498.00", "1107.00", "1451.00", "616.00", "674.50"};

    @Autowired private JdbcTemplate jdbc;

    private UUID caja;
    private UUID bisa;
    private UUID altoke;
    private UUID efectivo;
    private UUID mami;
    private UUID supplier;
    private final Map<String, UUID> categories = new HashMap<>();
    private final Map<Integer, UUID> sessions = new HashMap<>();
    private final Map<String, UUID> purchases = new HashMap<>();
    private final Map<String, UUID> ids = new HashMap<>();

    @BeforeEach
    void setUp() {
        // Room for the rows of production: their numbers, dates and names are unique
        jdbc.execute("DROP INDEX IF EXISTS uq_cash_sessions_operation_date");
        jdbc.update("UPDATE cash_sessions SET session_number = session_number + 1000000000 "
            + "WHERE session_number IN (151, 155, 174, 176)");
        jdbc.update("UPDATE sales SET sale_number = sale_number || '-it' "
            + "WHERE sale_number IN ('VTA-001183', 'VTA-001184', 'VTA-000345', 'VTA-000374')");
        jdbc.update("UPDATE purchases SET purchase_number = purchase_number || '-it' WHERE purchase_number = ANY (?)",
            (Object) PURCHASES);
        jdbc.update("UPDATE financial_accounts SET name = name || ' it' "
            + "WHERE LOWER(name) IN ('altoke', 'anticipo mami') AND deleted_at IS NULL");
        jdbc.update("UPDATE creditors SET name = name || ' it' WHERE LOWER(name) = 'mami'");
        jdbc.update("DELETE FROM cash_no_attention_days WHERE no_attention_date = '2026-12-03'");

        caja = jdbc.queryForObject("SELECT id FROM financial_accounts WHERE is_cash_account", UUID.class);
        bisa = account("Bisa");
        efectivo = account("Efectivo");
        altoke = jdbc.queryForObject("INSERT INTO financial_accounts (name, color, created_by) "
            + "VALUES ('Altoke', '#111111', 'it') RETURNING id", UUID.class);
        mami = jdbc.queryForObject("INSERT INTO creditors (name, created_by) VALUES ('Mami', 'it') RETURNING id",
            UUID.class);
        String supplierTag = UUID.randomUUID().toString().substring(0, 8);
        supplier = jdbc.queryForObject("INSERT INTO suppliers (name, code, created_by) VALUES (?, ?, 'it') RETURNING id",
            UUID.class, "Proveedor IT " + supplierTag, "IT-" + supplierTag);

        categories.put("otherIncome", category("Otro Ingreso", "INGRESO"));
        categories.put("otherExpense", category("Otro gasto", "GASTO"));
        categories.put("owner", category("Utilidad", "GASTO"));
        categories.put("sales", jdbc.queryForObject(
            "SELECT id FROM financial_categories WHERE is_sales_default AND deleted_at IS NULL", UUID.class));
        categories.put("surplus", bySystemKey("CASH_SURPLUS"));
        categories.put("shortage", bySystemKey("CASH_SHORTAGE"));
        categories.put("payment", bySystemKey("PURCHASE_PAYMENT"));
        categories.put("shipping", bySystemKey("PURCHASE_SHIPPING"));
    }

    @Test
    @DisplayName("Conciliación nov-dic: deja Bisa y Altoke como el banco, Caja igual, la plata de Mami en su cuenta "
        + "y cada caja con su resultado real, sin borrar nada")
    void reconcilesTheAccountsAndTheCashSessions() {
        seedProduction();
        Map<String, BigDecimal> before = balances();
        Map<String, BigDecimal> ledgerBefore = ledgers();
        long movementsBefore = count("SELECT count(*) FROM financial_transactions");

        runFix();

        UUID anticipo = account("Anticipo Mami");
        Map<String, BigDecimal> after = balances();
        assertThat(after.get("bisa").subtract(before.get("bisa"))).isEqualByComparingTo("-9492.14");
        assertThat(after.get("altoke").subtract(before.get("altoke"))).isEqualByComparingTo("-1993.35");
        assertThat(after.get("efectivo").subtract(before.get("efectivo"))).isEqualByComparingTo("4931.17");
        assertThat(after.get("caja")).isEqualByComparingTo(before.get("caja"));
        assertThat(balance(anticipo)).isEqualByComparingTo("6517.05");

        // The stored balances move exactly as the movements do (FIN-08)
        Map<String, BigDecimal> ledgerAfter = ledgers();
        for (String name : List.of("bisa", "altoke", "efectivo", "caja")) {
            assertThat(ledgerAfter.get(name).subtract(ledgerBefore.get(name)))
                .as(name).isEqualByComparingTo(after.get(name).subtract(before.get(name)));
        }
        assertThat(ledger(anticipo)).isEqualByComparingTo("6517.05");

        // Cash sessions: their real result, and the expected cash of ExpectedCashCalculator (CAJ-03)
        assertSession(155, "3054.50", "1317.00", "7252.60", "190.00");
        assertSession(174, "1634.00", "0.00", "5278.30", "-23.00");
        assertSession(176, "2470.00", "1445.00", "5665.70", "-26.00");
        for (int number : List.of(155, 174, 176)) {
            assertThat(expectedByFormula(sessions.get(number))).as("#" + number)
                .isEqualByComparingTo(jdbc.queryForObject("SELECT expected_cash FROM cash_sessions WHERE id = ?",
                    BigDecimal.class, sessions.get(number)));
        }

        // Nothing is deleted: what never happened is voided with a reason
        assertThat(count("SELECT count(*) FROM financial_transactions")).isEqualTo(movementsBefore + 23);
        for (String voided : List.of("surplus174", "surplus155", "bisaLoanBack", "altoke112", "paymentPED-H00003")) {
            Map<String, Object> row = jdbc.queryForMap("SELECT status, void_reason FROM financial_transactions "
                + "WHERE id = ?", ids.get(voided));
            assertThat(row.get("status")).as(voided).isEqualTo("ANULADO");
            assertThat((String) row.get("void_reason")).as(voided).contains("Conciliación");
        }

        // What happened in the wrong account is edited, with a note
        assertThat(destination(ids.get("withdrawal174"))).isEqualTo(anticipo);
        assertThat(source(ids.get("paymentPED-000054"))).isEqualTo(anticipo);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM purchase_payments WHERE account_id = ? AND status = 'ACTIVO'",
            Long.class, anticipo)).isEqualTo(17L);
        Map<String, Object> majue = jdbc.queryForMap("SELECT source_account_id, cash_session_id, notes "
            + "FROM financial_transactions WHERE id = ?", ids.get("paymentPED-000088"));
        assertThat(majue.get("source_account_id")).isEqualTo(anticipo);
        assertThat(majue.get("cash_session_id")).isNull();
        assertThat((String) majue.get("notes")).contains("Conciliación");
        Map<String, Object> withdrawal176 = jdbc.queryForMap("SELECT destination_account_id, amount "
            + "FROM financial_transactions WHERE id = ?", ids.get("withdrawal176"));
        assertThat(withdrawal176.get("destination_account_id")).isEqualTo(efectivo);
        assertThat((BigDecimal) withdrawal176.get("amount")).isEqualByComparingTo("2000.00");
        assertThat(destination(ids.get("loan151"))).isEqualTo(bisa);
        assertThat(jdbc.queryForObject("SELECT category_id FROM financial_transactions WHERE id = ?", UUID.class,
            ids.get("power174"))).isEqualTo(categories.get("otherExpense"));

        // The sales of 03/12 go to their day; VTA-001183 was partly paid by QR; the two of 09/11, by QR
        Map<String, Object> sale1183 = jdbc.queryForMap("SELECT payment_method, amount_cash, amount_qr, operation_date "
            + "FROM sales WHERE sale_number = 'VTA-001183'");
        assertThat(sale1183.get("payment_method")).isEqualTo("MIXTO");
        assertThat((BigDecimal) sale1183.get("amount_cash")).isEqualByComparingTo("1713.00");
        assertThat((BigDecimal) sale1183.get("amount_qr")).isEqualByComparingTo("454.00");
        assertThat(sale1183.get("operation_date").toString()).isEqualTo("2026-12-03");
        assertThat(jdbc.queryForObject("SELECT operation_date::text FROM sales WHERE sale_number = 'VTA-001184'",
            String.class)).isEqualTo("2026-12-03");
        assertThat(jdbc.queryForObject("SELECT SUM(amount) FROM financial_transactions t JOIN sales s ON s.id = t.sale_id "
            + "WHERE s.sale_number = 'VTA-001183' AND t.status = 'ACTIVO' AND t.operation_date = '2026-12-03'",
            BigDecimal.class)).isEqualByComparingTo("2167.00");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM financial_transactions t JOIN sales s ON s.id = t.sale_id "
            + "WHERE s.sale_number IN ('VTA-000345', 'VTA-000374') AND s.payment_method = 'QR' "
            + "AND t.status = 'ACTIVO' AND t.source_account_id = ?", Long.class, altoke)).isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT comment FROM cash_no_attention_days WHERE no_attention_date = '2026-12-03'",
            String.class)).startsWith("Hubo atención");

        // Mami's shippings: Vikingos paid 29 from the advances, Green Vibe had none; Sativa H00003 waits unpaid
        Map<String, Object> vikingos = jdbc.queryForMap("SELECT shipping_cost, total_amount FROM purchases WHERE id = ?",
            purchases.get("PED-000080"));
        assertThat((BigDecimal) vikingos.get("shipping_cost")).isEqualByComparingTo("29.00");
        assertThat((BigDecimal) vikingos.get("total_amount")).isEqualByComparingTo("580.00");
        assertThat(jdbc.queryForObject("SELECT amount FROM financial_transactions WHERE purchase_id = ? "
            + "AND category_id = ? AND status = 'ACTIVO' AND source_account_id = ?", BigDecimal.class,
            purchases.get("PED-000080"), categories.get("shipping"), anticipo)).isEqualByComparingTo("29.00");
        assertThat(jdbc.queryForObject("SELECT total_amount FROM purchases WHERE id = ?", BigDecimal.class,
            purchases.get("PED-000076"))).isEqualByComparingTo("372.00");
        assertThat(count("SELECT count(*) FROM purchase_shipping_charges WHERE creditor_id = '" + mami
            + "' AND status = 'ACTIVO'")).isZero();
        assertThat(jdbc.queryForObject("SELECT paid_amount FROM purchases WHERE id = ?", BigDecimal.class,
            purchases.get("PED-H00003"))).isEqualByComparingTo("0.00");
        assertThat(jdbc.queryForObject("SELECT status FROM purchase_payments WHERE financial_transaction_id = ?",
            String.class, ids.get("paymentPED-H00003"))).isEqualTo("ANULADO");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM purchase_revisions WHERE purchase_id = ANY (?)",
            Long.class, (Object) purchases.values().toArray(new UUID[0]))).isEqualTo(19L);
    }

    @Test
    @DisplayName("Conciliación nov-dic: sin la caja #176 del 04/12 (otra base) no cambia nada")
    void changesNothingOutsideProduction() {
        Map<String, BigDecimal> before = balances();
        long movements = count("SELECT count(*) FROM financial_transactions");

        runFix();

        assertThat(balances()).isEqualTo(before);
        assertThat(count("SELECT count(*) FROM financial_transactions")).isEqualTo(movements);
        assertThat(count("SELECT count(*) FROM financial_accounts WHERE name = 'Anticipo Mami'")).isZero();
    }

    @Test
    @DisplayName("Conciliación nov-dic: aplicada a mano en producción, cuando Flyway la corre otra vez no cambia nada")
    void changesNothingWhenAlreadyApplied() {
        seedProduction();
        runFix();
        Map<String, BigDecimal> balances = balances();
        BigDecimal anticipo = balance(account("Anticipo Mami"));
        long movements = count("SELECT count(*) FROM financial_transactions");
        long voided = count("SELECT count(*) FROM financial_transactions WHERE status = 'ANULADO'");
        long revisions = count("SELECT count(*) FROM purchase_revisions");

        runFix();

        assertThat(balances()).isEqualTo(balances);
        assertThat(balance(account("Anticipo Mami"))).isEqualByComparingTo(anticipo);
        assertThat(count("SELECT count(*) FROM financial_transactions")).isEqualTo(movements);
        assertThat(count("SELECT count(*) FROM financial_transactions WHERE status = 'ANULADO'")).isEqualTo(voided);
        assertThat(count("SELECT count(*) FROM purchase_revisions")).isEqualTo(revisions);
        assertSession(174, "1634.00", "0.00", "5278.30", "-23.00");
    }

    @Test
    @DisplayName("Conciliación nov-dic: si ya hay una cuenta Anticipo Mami que no es de la conciliación, falla")
    void failsWhenAnotherAnticipoMamiExists() {
        seedProduction();
        jdbc.update("INSERT INTO financial_accounts (name, color, created_by) VALUES ('Anticipo Mami', '#222222', 'it')");

        assertThatThrownBy(this::runFix).hasMessageContaining("ya existe la cuenta Anticipo Mami");
    }

    @Test
    @DisplayName("Conciliación nov-dic: si un movimiento ya cambió, falla y no aplica nada")
    void failsWhenAMovementChanged() {
        seedProduction();
        jdbc.update("UPDATE financial_transactions SET amount = 408.00 WHERE id = ?", ids.get("surplus174"));

        assertThatThrownBy(this::runFix).hasMessageContaining("sobrante de la #174");
    }

    // -------------------------------------------------------------------------------------------------------------
    // The rows of production on 07/12/2026 that the fix touches
    // -------------------------------------------------------------------------------------------------------------

    private void seedProduction() {
        UUID s151 = session(151, "2026-11-04", "7415.90", "2213.00", "468.00", "7452.90", "7565.90", "113.00");
        UUID s155 = session(155, "2026-11-09", "5053.10", "3138.50", "1233.00", "7336.60", "7442.60", "106.00");
        UUID s174 = session(174, "2026-12-01", "11461.60", "1634.00", "0.00", "4848.30", "5255.30", "407.00");
        UUID s176 = session(176, "2026-12-04", "6357.30", "2924.00", "991.00", "5639.70", "5639.70", "0.00");

        // #174: 6,000 withdrawal, power bill as Utilidad, Majue, other expenses and the 407 surplus
        ids.put("withdrawal174", transfer(caja, bisa, "6000.00", "2026-12-01", "Retiro de caja a Bisa", s174));
        ids.put("power174", expense(caja, categories.get("owner"), "615.40", "2026-12-01",
            "SEGUNDO PAGO DE LUZ DICIEMBRE SALIO DE CAJA 01/12/26", s174, null));
        expense(caja, categories.get("otherExpense"), "1201.90", "2026-12-01", "Otros gastos", s174, null);
        ids.put("surplus174", income(caja, categories.get("surplus"), "407.00", "2026-12-01",
            "Sobrante al cierre de caja #174", s174));
        // #176: the 2,480 "to Altoke", other expenses and the two sales of 03/12
        ids.put("withdrawal176", transfer(caja, altoke, "2480.00", "2026-12-04", "Retiro de caja a Altoke", s176));
        expense(caja, categories.get("payment"), "1161.60", "2026-12-04", "Otros pedidos", s176, null);
        sale("VTA-001183", s176, "2167.00", "2026-12-04");
        sale("VTA-001184", s176, "131.00", "2026-12-04");
        jdbc.update("INSERT INTO cash_no_attention_days (no_attention_date, comment, cash_session_id, marked_by) "
            + "VALUES ('2026-12-03', 'no hubo atencion', ?, 'it')", s176);
        // #155: two QR sales loaded as cash, other expenses and the 106 surplus
        expense(caja, categories.get("payment"), "855.00", "2026-11-09", "Otros pedidos", s155, null);
        sale("VTA-000345", s155, "37.00", "2026-11-09");
        sale("VTA-000374", s155, "47.00", "2026-11-09");
        ids.put("surplus155", income(caja, categories.get("surplus"), "106.00", "2026-11-09",
            "Sobrante al cierre de caja #155", s155));
        // #151: the loan as "Oficina Jorge", and its return as income in Bisa
        ids.put("loan151", transfer(caja, efectivo, "100.00", "2026-11-04", "Oficina Jorge", s151));
        ids.put("bisaLoanBack", income(bisa, categories.get("otherIncome"), "100.00", "2026-11-12",
            "100 que se le pago a jorge el 4/11 no se registro el gasto", null));
        ids.put("altoke112", income(altoke, categories.get("otherIncome"), "112.00", "2026-11-18",
            "Ventas efectivo que eran QR", null));

        // Orders: the 16 of 01/12 from Bisa, Majue from #174, Sativa H00003, and Mami's two shippings
        for (int i = 0; i < AMOUNTS.length; i++) {
            String number = PURCHASES[i];
            BigDecimal shipping = switch (number) {
                case "PED-000080" -> new BigDecimal("30.00");
                case "PED-000076" -> new BigDecimal("25.00");
                default -> BigDecimal.ZERO;
            };
            UUID purchase = purchase(number, AMOUNTS[i], shipping, AMOUNTS[i]);
            ids.put("payment" + number, payment(purchase, number, bisa, AMOUNTS[i], null));
            if (shipping.signum() > 0) {
                jdbc.update("INSERT INTO purchase_shipping_charges (purchase_id, creditor_id, amount, charge_date, "
                    + "operation_date, created_by) VALUES (?, ?, ?, '2026-11-27 17:31+00', '2026-11-27', 'it')",
                    purchase, mami, shipping);
            }
        }
        UUID majue = purchase("PED-000088", "430.00", BigDecimal.ZERO, "430.00");
        ids.put("paymentPED-000088", payment(majue, "PED-000088", caja, "430.00", s174));
        UUID sativa = purchase("PED-H00003", "435.00", BigDecimal.ZERO, "435.00");
        ids.put("paymentPED-H00003", payment(sativa, "PED-H00003", bisa, "435.00", null));
        sessions.putAll(Map.of(151, s151, 155, s155, 174, s174, 176, s176));
    }

    private UUID session(int number, String day, String opening, String cash, String qr, String expected,
                         String closing, String difference) {
        return jdbc.queryForObject("INSERT INTO cash_sessions (session_number, status, opening_amount, opened_by, "
                + "opened_at, operation_date, closing_amount, closed_by, closed_at, total_sales_cash, total_sales_qr, "
                + "total_sales, expected_cash, difference) VALUES (?, 'CERRADA', ?::numeric, 'it', (?::date + time '11:00') "
                + "AT TIME ZONE 'America/La_Paz', ?::date, ?::numeric, 'it', (?::date + time '19:00') AT TIME ZONE "
                + "'America/La_Paz', ?::numeric, ?::numeric, ?::numeric + ?::numeric, ?::numeric, ?::numeric) RETURNING id",
            UUID.class, number, opening, day, day, closing, day, cash, qr, cash, qr, expected, difference);
    }

    private UUID movement(String type, UUID source, UUID destination, UUID category, String amount, String day,
                          String description, UUID session, UUID purchase, UUID sale) {
        return jdbc.queryForObject("INSERT INTO financial_transactions (type, source_account_id, destination_account_id, "
                + "category_id, amount, transaction_date, operation_date, description, cash_session_id, purchase_id, "
                + "sale_id, created_by) VALUES (?, ?, ?, ?, ?::numeric, (?::date + time '15:00') AT TIME ZONE "
                + "'America/La_Paz', ?::date, ?, ?, ?, ?, 'it') RETURNING id",
            UUID.class, type, source, destination, category, amount, day, day, description, session, purchase, sale);
    }

    private UUID transfer(UUID from, UUID to, String amount, String day, String description, UUID session) {
        UUID id = movement("TRANSFERENCIA", from, to, null, amount, day, description, session, null, null);
        move(from, "-" + amount);
        move(to, amount);
        return id;
    }

    private UUID income(UUID account, UUID category, String amount, String day, String description, UUID session) {
        UUID id = movement("INGRESO_MANUAL", account, null, category, amount, day, description, session, null, null);
        move(account, amount);
        return id;
    }

    private UUID expense(UUID account, UUID category, String amount, String day, String description, UUID session,
                         UUID purchase) {
        UUID id = movement("GASTO_MANUAL", account, null, category, amount, day, description, session, purchase, null);
        move(account, "-" + amount);
        return id;
    }

    private void sale(String number, UUID session, String amount, String day) {
        UUID sale = jdbc.queryForObject("INSERT INTO sales (sale_number, cash_session_id, payment_method, subtotal_amount, "
                + "total_amount, amount_cash, amount_qr, amount_received, change_given, created_by, operation_date) "
                + "VALUES (?, ?, 'EFECTIVO', ?::numeric, ?::numeric, ?::numeric, 0, ?::numeric, 0, 'it', ?::date) "
                + "RETURNING id",
            UUID.class, number, session, amount, amount, amount, amount, day);
        movement("VENTA_INGRESO", caja, null, categories.get("sales"), amount, day, "Venta #" + number + " (Efectivo)",
            null, null, sale);
        move(caja, amount);
    }

    private UUID purchase(String number, String items, BigDecimal shipping, String paid) {
        UUID id = jdbc.queryForObject("INSERT INTO purchases (purchase_number, supplier_id, purchase_date, items_total, "
                + "shipping_cost, total_amount, paid_amount, created_by) VALUES (?, ?, '2026-11-20', ?::numeric, ?, "
                + "?::numeric + ?, ?::numeric, 'it') RETURNING id",
            UUID.class, number, supplier, items, shipping, items, shipping, paid);
        purchases.put(number, id);
        return id;
    }

    private UUID payment(UUID purchase, String number, UUID account, String amount, UUID session) {
        String day = "2026-12-01";
        UUID tx = expense(account, categories.get("payment"), amount, day, "Pago pedido " + number, session, purchase);
        jdbc.update("INSERT INTO purchase_payments (purchase_id, account_id, amount, payment_date, financial_transaction_id, "
                + "operation_date, created_by) VALUES (?, ?, ?::numeric, '2026-12-01 21:00+00', ?, ?::date, 'it')",
            purchase, account, amount, tx, day);
        return tx;
    }

    // -------------------------------------------------------------------------------------------------------------

    private void runFix() {
        try {
            // One statement, so the dollar-quoted blocks stay whole; same connection as the test transaction
            jdbc.execute(new ClassPathResource(FIX).getContentAsString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private UUID account(String name) {
        return jdbc.queryForObject("SELECT id FROM financial_accounts WHERE LOWER(name) = LOWER(?) AND deleted_at IS NULL",
            UUID.class, name);
    }

    private UUID category(String name, String type) {
        List<UUID> found = jdbc.queryForList("SELECT id FROM financial_categories WHERE LOWER(name) = LOWER(?) "
            + "AND type = ? AND deleted_at IS NULL", UUID.class, name, type);
        if (found.size() == 1) {
            return found.get(0);
        }
        jdbc.update("UPDATE financial_categories SET name = name || ' it' WHERE LOWER(name) = LOWER(?) AND type = ?",
            name, type);
        return jdbc.queryForObject("INSERT INTO financial_categories (name, type) VALUES (?, ?) RETURNING id",
            UUID.class, name, type);
    }

    private UUID bySystemKey(String key) {
        return jdbc.queryForObject("SELECT id FROM financial_categories WHERE system_key = ? AND deleted_at IS NULL",
            UUID.class, key);
    }

    private void move(UUID account, String amount) {
        jdbc.update("UPDATE financial_accounts SET current_balance = current_balance + ?::numeric WHERE id = ?",
            amount, account);
    }

    private Map<String, BigDecimal> balances() {
        return Map.of("caja", balance(caja), "bisa", balance(bisa), "altoke", balanceOrZero(altoke),
            "efectivo", balance(efectivo));
    }

    private Map<String, BigDecimal> ledgers() {
        return Map.of("caja", ledger(caja), "bisa", ledger(bisa), "altoke", ledger(altoke), "efectivo", ledger(efectivo));
    }

    private BigDecimal balance(UUID account) {
        return jdbc.queryForObject("SELECT current_balance FROM financial_accounts WHERE id = ?", BigDecimal.class, account);
    }

    private BigDecimal balanceOrZero(UUID account) {
        return account == null ? BigDecimal.ZERO : balance(account);
    }

    /** What the active movements add up to for an account (FIN-08), historical ones left out. */
    private BigDecimal ledger(UUID account) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(CASE "
                + "WHEN type = 'TRANSFERENCIA' AND destination_account_id = ? THEN amount "
                + "WHEN type IN ('TRANSFERENCIA', 'GASTO_MANUAL') THEN -amount ELSE amount END), 0) "
                + "FROM financial_transactions WHERE status = 'ACTIVO' AND historical_import_id IS NULL "
                + "AND (source_account_id = ? OR destination_account_id = ?)",
            BigDecimal.class, account, account, account);
    }

    /** Opening + cash sales + cash in − cash out, closing adjustments left out (ExpectedCashCalculator). */
    private BigDecimal expectedByFormula(UUID session) {
        return jdbc.queryForObject("SELECT s.opening_amount + s.total_sales_cash + COALESCE(SUM(CASE "
                + "WHEN t.type = 'TRANSFERENCIA' AND t.destination_account_id = ? THEN t.amount "
                + "WHEN t.type = 'INGRESO_MANUAL' AND t.source_account_id = ? THEN t.amount "
                + "WHEN t.type IN ('GASTO_MANUAL', 'TRANSFERENCIA') AND t.source_account_id = ? THEN -t.amount "
                + "ELSE 0 END), 0) FROM cash_sessions s LEFT JOIN financial_transactions t ON t.cash_session_id = s.id "
                + "AND t.status = 'ACTIVO' AND t.category_id IS DISTINCT FROM ? AND t.category_id IS DISTINCT FROM ? "
                + "WHERE s.id = ? GROUP BY s.opening_amount, s.total_sales_cash",
            BigDecimal.class, caja, caja, caja, categories.get("surplus"), categories.get("shortage"), session);
    }

    private void assertSession(int number, String cash, String qr, String expected, String difference) {
        Map<String, Object> row = jdbc.queryForMap("SELECT total_sales_cash, total_sales_qr, expected_cash, difference "
            + "FROM cash_sessions WHERE id = ?", sessions.get(number));
        assertThat((BigDecimal) row.get("total_sales_cash")).as("#" + number).isEqualByComparingTo(cash);
        assertThat((BigDecimal) row.get("total_sales_qr")).as("#" + number).isEqualByComparingTo(qr);
        assertThat((BigDecimal) row.get("expected_cash")).as("#" + number).isEqualByComparingTo(expected);
        assertThat((BigDecimal) row.get("difference")).as("#" + number).isEqualByComparingTo(difference);
    }

    private UUID source(UUID tx) {
        return jdbc.queryForObject("SELECT source_account_id FROM financial_transactions WHERE id = ?", UUID.class, tx);
    }

    private UUID destination(UUID tx) {
        return jdbc.queryForObject("SELECT destination_account_id FROM financial_transactions WHERE id = ?", UUID.class, tx);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }
}
