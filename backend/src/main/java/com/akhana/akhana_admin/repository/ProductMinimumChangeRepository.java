package com.akhana.akhana_admin.repository;

import com.akhana.akhana_admin.model.ProductMinimumChange;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ProductMinimumChangeRepository extends JpaRepository<ProductMinimumChange, UUID> {

    // INV-04: the change in force of each product, its last one; a null minimum means the suggested one
    @Query("SELECT c FROM ProductMinimumChange c WHERE c.seq = "
         + "(SELECT MAX(l.seq) FROM ProductMinimumChange l WHERE l.productId = c.productId)")
    List<ProductMinimumChange> findCurrent();
}
