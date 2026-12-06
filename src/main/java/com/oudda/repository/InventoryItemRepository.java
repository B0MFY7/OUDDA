package com.oudda.repository;

import com.oudda.model.Asset;
import com.oudda.model.Inventory;
import com.oudda.model.InventoryItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface InventoryItemRepository extends JpaRepository<InventoryItem, Long> {

    List<InventoryItem> findByInventoryOrderByCreatedAtAsc(Inventory inventory);

    Optional<InventoryItem> findByInventoryAndAsset(Inventory inventory, Asset asset);

    long countByInventoryAndResult(Inventory inventory, InventoryItem.InventoryResult result);

    List<InventoryItem> findByInventoryAndResult(Inventory inventory, InventoryItem.InventoryResult result);
}
