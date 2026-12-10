package com.akhana.akhana_admin.repository;

import com.akhana.akhana_admin.model.InventorySettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface InventorySettingsRepository extends JpaRepository<InventorySettings, Short> {
}
