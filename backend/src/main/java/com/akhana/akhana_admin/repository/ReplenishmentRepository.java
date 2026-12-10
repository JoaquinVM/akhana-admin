package com.akhana.akhana_admin.repository;

import com.akhana.akhana_admin.model.Product;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read-only sums of the replenishment and the inventory analysis (INV-04, INV-17, INV-19 to INV-21). */
@org.springframework.stereotype.Repository
public interface ReplenishmentRepository extends org.springframework.data.repository.Repository<Product, UUID> {

    // INV-04 (decision D2): what each product sold or consumed in the range of store days (sales by day of operation,
    // CAJ-11), in base units: normal and at-cost sales and consumptions, voided ones left out. Rows of {product id,
    // quantity}. Lines waiting for their product or closed as unidentified (POS-12) do not count
    @Query(value = "SELECT product_id, SUM(qty) FROM ("
                 + "SELECT i.product_id, COALESCE(i.base_quantity, i.quantity) AS qty FROM sale_items i "
                 + "JOIN sales s ON s.id = i.sale_id WHERE s.status = 'COMPLETADA' "
                 + "AND s.operation_date BETWEEN :from AND :to "
                 + "AND (i.free_line_type IS NULL OR COALESCE(i.assignment_status, '') = 'ASIGNADO') "
                 + "UNION ALL "
                 + "SELECT ci.product_id, COALESCE(ci.base_quantity, ci.quantity) FROM consumption_items ci "
                 + "JOIN consumptions c ON c.id = ci.consumption_id WHERE c.status = 'REGISTRADO' "
                 + "AND c.consumption_date BETWEEN :from AND :to"
                 + ") t GROUP BY product_id",
           nativeQuery = true)
    List<Object[]> sumDemand(@Param("from") LocalDate from, @Param("to") LocalDate to);

    // INV-04 (decision D3): the days each supplier took, on average, in its last :sample delivered purchases (delivery
    // date less purchase date), voided ones left out. Rows of {supplier id, average days}
    @Query(value = "SELECT supplier_id, AVG(days) FROM ("
                 + "SELECT supplier_id, (delivery_date - purchase_date) AS days, ROW_NUMBER() OVER ("
                 + "PARTITION BY supplier_id ORDER BY delivery_date DESC, created_at DESC) AS rn FROM purchases "
                 + "WHERE status <> 'ANULADO' AND delivery_status = 'ENTREGADO' AND delivery_date IS NOT NULL "
                 + "AND delivery_date >= purchase_date"
                 + ") t WHERE rn <= :sample GROUP BY supplier_id",
           nativeQuery = true)
    List<Object[]> averageLeadDays(@Param("sample") int sample);

    // INV-19: the package of the last purchase of each product (null: bought by unit or kilo), from the active lines
    // of purchases that are not voided. A bonus line (COM-28) says what came free, not how it is bought. Rows of
    // {product id, package id}
    @Query(value = "SELECT DISTINCT ON (i.product_id) i.product_id, i.presentation_id FROM purchase_items i "
                 + "JOIN purchases p ON p.id = i.purchase_id WHERE p.status <> 'ANULADO' AND i.removed_at IS NULL "
                 + "AND NOT i.bonus "
                 + "ORDER BY i.product_id, p.purchase_date DESC, p.created_at DESC",
           nativeQuery = true)
    List<Object[]> lastPurchasePackages();

    // INV-17: per product, its last count line in a confirmed count before an instant (the start of today) and its
    // last one at all. Rows of {product id, last before, last}
    @Query(value = "SELECT l.product_id, MAX(l.counted_at) FILTER (WHERE l.counted_at < :before), MAX(l.counted_at) "
                 + "FROM stock_count_lines l JOIN stock_counts c ON c.id = l.stock_count_id "
                 + "WHERE c.status = 'CONFIRMADO' GROUP BY l.product_id",
           nativeQuery = true)
    List<Object[]> lastConfirmedCounts(@Param("before") java.time.Instant before);

    // INV-17: the accuracy of the counts confirmed since an instant, initial loads left out. One row of {products
    // counted, products without difference, Bs of the differences (absolute)}
    @Query(value = "SELECT COUNT(*), COUNT(*) FILTER (WHERE l.counted_quantity = l.expected_quantity), "
                 + "COALESCE(SUM((SELECT COALESCE(SUM(ABS(m.stock_value)), 0) FROM stock_movements m "
                 + "WHERE m.stock_count_line_id = l.id AND m.type = 'COUNT_ADJUSTMENT')), 0) "
                 + "FROM stock_count_lines l JOIN stock_counts c ON c.id = l.stock_count_id "
                 + "WHERE c.status = 'CONFIRMADO' AND c.closed_at >= :since AND NOT l.initial_load",
           nativeQuery = true)
    List<Object[]> countAccuracy(@Param("since") java.time.Instant since);

    // INV-21: the balance of each product before an instant: its last kardex row. Rows of {product id, quantity, value}
    @Query(value = "SELECT DISTINCT ON (product_id) product_id, balance_quantity, balance_value FROM stock_movements "
                 + "WHERE created_at < :before ORDER BY product_id, seq DESC",
           nativeQuery = true)
    List<Object[]> balancesBefore(@Param("before") java.time.Instant before);

    // INV-21: the kardex rows of a range of instants, by product and in their order. Rows of {product id, created at,
    // type, quantity, value, balance quantity, balance value}
    @Query(value = "SELECT product_id, created_at, type, quantity, stock_value, balance_quantity, balance_value "
                 + "FROM stock_movements WHERE created_at >= :from AND created_at < :to ORDER BY product_id, seq",
           nativeQuery = true)
    List<Object[]> movementsBetween(@Param("from") java.time.Instant from, @Param("to") java.time.Instant to);

    // INV-21: the lines of the active sales of a range of days of operation, as SaleRepository#findReportLines but with
    // the day ('YYYY-MM-DD') where that one has the month, so a product's profit can start the day it controls stock
    @Query(value = "SELECT s.id, to_char(s.operation_date, 'YYYY-MM-DD'), s.sale_type, "
                 + "s.total_amount, sup.id, sup.name, COALESCE(i.base_quantity, i.quantity), i.subtotal, "
                 + "COALESCE(i.base_quantity, i.quantity) * i.unit_cost, " + com.akhana.akhana_admin.repository.SaleRepository.NORMAL_LINE + ", "
                 + "i.free_line_type IS NOT NULL, p.id, p.name "
                 + "FROM sale_items i JOIN sales s ON s.id = i.sale_id JOIN products p ON p.id = i.product_id "
                 + "LEFT JOIN suppliers sup ON sup.id = p.supplier_id "
                 + "WHERE s.status = 'COMPLETADA' AND s.operation_date BETWEEN :from AND :to",
           nativeQuery = true)
    List<Object[]> findSaleLinesByDay(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
