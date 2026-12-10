package com.akhana.akhana_admin.repository;

import com.akhana.akhana_admin.model.CustomerReturn;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CustomerReturnRepository extends JpaRepository<CustomerReturn, UUID> {

    // Like sales, the numbers come from a database sequence (T-06)
    @Query(value = "SELECT nextval('customer_return_number_seq')", nativeQuery = true)
    long nextReturnNumber();

    Optional<CustomerReturn> findByClientRequestId(UUID clientRequestId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM CustomerReturn r WHERE r.id = :id")
    Optional<CustomerReturn> findByIdForUpdate(@Param("id") UUID id);

    @Query("SELECT r FROM CustomerReturn r JOIN FETCH r.product WHERE r.cashSessionId = :sessionId ORDER BY r.createdAt DESC")
    List<CustomerReturn> findBySession(@Param("sessionId") UUID sessionId);

    // INV-13 with FIN-10: what active returns took off each day of the store, by the day of their session (CAJ-11)
    @Query("SELECT r.operationDate, SUM(r.amount) FROM CustomerReturn r "
        + "WHERE r.status = com.akhana.akhana_admin.model.PurchasePaymentRecordStatus.ACTIVO "
        + "AND r.operationDate BETWEEN :from AND :to GROUP BY r.operationDate")
    List<Object[]> sumByDay(@Param("from") LocalDate from, @Param("to") LocalDate to);
}
