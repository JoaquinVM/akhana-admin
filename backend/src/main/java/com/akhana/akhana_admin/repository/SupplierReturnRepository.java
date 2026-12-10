package com.akhana.akhana_admin.repository;

import com.akhana.akhana_admin.model.SupplierReturn;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SupplierReturnRepository extends JpaRepository<SupplierReturn, UUID> {

    // Like purchases, the numbers come from a database sequence (T-06)
    @Query(value = "SELECT nextval('supplier_return_number_seq')", nativeQuery = true)
    long nextReturnNumber();

    Optional<SupplierReturn> findByClientRequestId(UUID clientRequestId);

    // INV-16: the credit the active returns left with the supplier
    @Query("SELECT COALESCE(SUM(r.creditAmount), 0) FROM SupplierReturn r WHERE r.supplier.id = :supplierId "
        + "AND r.status = com.akhana.akhana_admin.model.PurchasePaymentRecordStatus.ACTIVO")
    BigDecimal sumActiveCredit(@Param("supplierId") UUID supplierId);

    // INV-16: what of that credit active payments of its purchases already took
    @Query("SELECT COALESCE(SUM(p.amount), 0) FROM PurchasePayment p WHERE p.supplierCredit = TRUE "
        + "AND p.status = com.akhana.akhana_admin.model.PurchasePaymentRecordStatus.ACTIVO "
        + "AND p.purchase.supplier.id = :supplierId")
    BigDecimal sumCreditUsed(@Param("supplierId") UUID supplierId);
}
