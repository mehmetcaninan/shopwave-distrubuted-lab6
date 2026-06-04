package com.shopwave.service;

import com.shopwave.client.InventoryRemoteClient;
import com.shopwave.client.dto.RemoteInventoryDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Stok işlemleri artık inventory-service üzerinden HTTP ile yapılır.
 * Monolith DB'de inventory tablosu yoktur (LAB-6).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryService {

    private final InventoryRemoteClient inventoryRemoteClient;

    public RemoteInventoryDto getByProductId(Long productId) {
        return inventoryRemoteClient.getByProductId(productId);
    }

    public int getAvailableQuantity(Long productId) {
        return inventoryRemoteClient.getByProductId(productId).getAvailable();
    }

    public List<RemoteInventoryDto> getLowStock(int threshold) {
        return inventoryRemoteClient.getLowStock(threshold);
    }

    public Map<Long, Integer> getAvailableByProductIds() {
        return inventoryRemoteClient.listAll().stream()
                .collect(Collectors.toMap(RemoteInventoryDto::getProductId, RemoteInventoryDto::getAvailable));
    }

    public void initStock(Long productId, int quantity) {
        inventoryRemoteClient.initStock(productId, quantity);
    }

    public void reserve(Long productId, int quantity) {
        log.debug("Remote reserve productId={} qty={}", productId, quantity);
        inventoryRemoteClient.reserve(productId, quantity);
    }

    public void release(Long productId, int quantity) {
        inventoryRemoteClient.release(productId, quantity);
    }

    public void deduct(Long productId, int quantity) {
        inventoryRemoteClient.deduct(productId, quantity);
    }

    public void addStock(Long productId, int quantity) {
        inventoryRemoteClient.addStock(productId, quantity);
    }
}
