package com.akhana.akhana_admin.integration;

import com.akhana.akhana_admin.dto.*;
import com.akhana.akhana_admin.model.*;
import com.akhana.akhana_admin.service.*;
import com.akhana.akhana_admin.service.impl.StoreFormat;
import jakarta.persistence.EntityManager;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * INV-21 against PostgreSQL: value, average stock, rotation, profit per Bs in stock and days of coverage, by product,
 * category and supplier, and their export to Excel. Only this test's products control their stock (rolled back).
 */
@SpringBootTest
@Transactional
class InventoryReportIntegrationTest {

    private static final String USER = "it-report";

    @Autowired private CashSessionService cashSessionService;
    @Autowired private SaleService saleService;
    @Autowired private PurchaseService purchaseService;
    @Autowired private ProductService productService;
    @Autowired private InventoryAnalysisService analysisService;
    @Autowired private ReportExportService exportService;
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
            UUID.class, "IT report " + tag, USER);
        supplier = jdbc.queryForObject("INSERT INTO suppliers (name, code, created_by) VALUES (?, ?, ?) RETURNING id",
            UUID.class, "IT Report " + tag, "ITP-" + tag, USER);
        jdbc.update("UPDATE product_stocks SET started_at = NULL");
        next();
    }

    private void next() {
        entityManager.flush();
        entityManager.clear();
    }

    /** Moves what happened now to noon of a store day, as if it happened then. */
    private void happenedOn(UUID product, String type, LocalDate day) {
        jdbc.update("UPDATE stock_movements SET created_at = (?::date + time '12:00') AT TIME ZONE 'America/La_Paz' "
            + "WHERE product_id = ? AND type = ?", day, product, type);
    }

    @Test
    @DisplayName("INV-21: 20 a Bs 10 hace 4 días, 5 vendidas a Bs 15 hace 2: promedio 17 (Bs 170), rotación 0,29, utilidad por Bs 0,15, 15 días de cobertura")
    void reportByProductCategoryAndSupplier() {
        ProductResponse tea = productService.createProduct(new ProductRequest("IT" + tag + "-TEA", "Té " + tag, category,
            supplier, null, List.of(), new BigDecimal("10.00"), new BigDecimal("15.00"), ProductStatus.ACTIVO, SaleUnit.UNIT,
            null, null, null, null), USER);
        next();
        LocalDate ordered = today.minusDays(4);
        purchaseService.registerPurchase(new PurchaseRequest(supplier, ordered,
            List.of(new PurchaseItemRequest(tea.id(), new BigDecimal("20"), new BigDecimal("10.00"), false, null)),
            BigDecimal.ZERO, null, false, null, DeliveryType.EN_TIENDA, DeliveryStatus.ENTREGADO, ordered, null), USER);
        next();
        saleService.registerSale(new SaleDetailRequest(
            List.of(new SaleItemRequest(tea.id(), new BigDecimal("5"), null)), null, PaymentMethod.QR, null, null, null,
            null, null, null, null, null, false), USER);
        next();
        // The product controls its stock since 4 days ago, when its purchase entered; the sale was 2 days ago
        jdbc.update("UPDATE product_stocks SET started_at = (?::date + time '11:00') AT TIME ZONE 'America/La_Paz' "
            + "WHERE product_id = ?", ordered, tea.id());
        happenedOn(tea.id(), "PURCHASE", ordered);
        happenedOn(tea.id(), "SALE", today.minusDays(2));
        next();

        InventoryReportResponse report = analysisService.getReport(today.minusDays(9), today);
        InventoryReportResponse.Row row = report.products().stream().filter(r -> r.id().equals(tea.id())).findFirst()
            .orElseThrow();
        // From the day it controls its stock: 5 days, at the end of each one 20, 20, 15, 15 and 15
        assertThat(row.days()).isEqualTo(5);
        assertThat(row.stock()).isEqualByComparingTo("15");
        assertThat(row.stockValue()).isEqualByComparingTo("150.00");
        assertThat(row.saleValue()).isEqualByComparingTo("225.00");
        assertThat(row.soldQuantity()).isEqualByComparingTo("5");
        assertThat(row.soldCost()).isEqualByComparingTo("50.00");
        assertThat(row.averageQuantity()).isEqualByComparingTo("17");
        assertThat(row.averageValue()).isEqualByComparingTo("170.00");
        // 5 ÷ 17 and 50 ÷ 170
        assertThat(row.rotationUnits()).isEqualByComparingTo("0.29");
        assertThat(row.rotationValue()).isEqualByComparingTo("0.29");
        // 5 × (15 − 10) = 25 ÷ 170
        assertThat(row.profit()).isEqualByComparingTo("25.00");
        assertThat(row.profitPerBs()).isEqualByComparingTo("0.15");
        // 15 left at 1 a day
        assertThat(row.coverageDays()).isEqualByComparingTo("15");

        InventoryReportResponse.Row byCategory = report.categories().stream().filter(r -> category.equals(r.id()))
            .findFirst().orElseThrow();
        assertThat(byCategory.productCount()).isEqualTo(1);
        assertThat(byCategory.stockValue()).isEqualByComparingTo("150.00");
        assertThat(byCategory.rotationValue()).isEqualByComparingTo("0.29");
        assertThat(byCategory.profitPerBs()).isEqualByComparingTo("0.15");
        // Bs 150 at Bs 10 a day
        assertThat(byCategory.coverageDays()).isEqualByComparingTo("15");
        assertThat(byCategory.stock()).isNull();
        InventoryReportResponse.Row bySupplier = report.suppliers().stream().filter(r -> supplier.equals(r.id()))
            .findFirst().orElseThrow();
        assertThat(bySupplier.averageValue()).isEqualByComparingTo("170.00");
        assertThat(report.totals().profit()).isEqualByComparingTo("25.00");
    }

    @Test
    @DisplayName("INV-21: se exporta a Excel con una hoja por producto, por categoría y por proveedor")
    void export() throws Exception {
        ReportFile file = exportService.exportInventory(today.minusDays(29), today);
        assertThat(file.fileName()).isEqualTo("akhana-inventory-" + today.minusDays(29) + "-" + today + ".xlsx");
        try (XSSFWorkbook workbook = new XSSFWorkbook(new ByteArrayInputStream(file.content()))) {
            assertThat(workbook.getSheetAt(0).getSheetName()).isEqualTo("Por producto");
            assertThat(workbook.getSheetAt(1).getSheetName()).isEqualTo("Por categoría");
            assertThat(workbook.getSheetAt(2).getSheetName()).isEqualTo("Por proveedor");
            assertThat(workbook.getSheetAt(0).getRow(2).getCell(14).getStringCellValue()).isEqualTo("Rotación (Bs)");
        }
    }

    @Test
    @DisplayName("INV-21: por defecto, los últimos 90 días; el rango no puede ir al revés")
    void range() {
        InventoryReportResponse report = analysisService.getReport(null, null);
        assertThat(report.to()).isEqualTo(today);
        assertThat(report.from()).isEqualTo(today.minusDays(89));
        assertThatThrownBy(() -> analysisService.getReport(today, today.minusDays(1)))
            .hasMessage("La fecha desde no puede ser posterior a la fecha hasta.");
    }
}
