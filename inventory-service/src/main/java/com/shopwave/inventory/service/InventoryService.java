package com.shopwave.inventory.service;

import com.shopwave.inventory.domain.Inventory;
import com.shopwave.inventory.dto.InventoryDto;
import com.shopwave.inventory.exception.InsufficientStockException;
import com.shopwave.inventory.exception.NotFoundException;
import com.shopwave.inventory.repository.InventoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
@RequiredArgsConstructor
public class InventoryService {

    private final InventoryRepository inventoryRepository;
    private final InventoryAuditService auditService;

    @Value("${shopwave.chaos.delay.enabled:false}")
    private boolean chaosDelayEnabled;
    @Value("${shopwave.chaos.delay.fixed-ms:0}")
    private long chaosDelayFixedMs;
    @Value("${shopwave.chaos.delay.jitter-ms:0}")
    private long chaosDelayJitterMs;

    @Transactional(readOnly = true)
    public InventoryDto getByProductId(Long productId) {
        return toDto(find(productId));
    }

    @Transactional(readOnly = true)
    public List<InventoryDto> listAll() {
        return inventoryRepository.findAll().stream().map(this::toDto).toList();
    }

    @Transactional(readOnly = true)
    public List<InventoryDto> getLowStock(int threshold) {
        return inventoryRepository.findLowStock(threshold).stream().map(this::toDto).toList();
    }

    @Transactional
    public InventoryDto initStock(Long productId, int quantity) {
        if (inventoryRepository.findByProductId(productId).isPresent()) {
            throw new IllegalArgumentException("Inventory already exists for product: " + productId);
        }
        Inventory inv = Inventory.builder()
                .productId(productId)
                .quantity(quantity)
                .reserved(0)
                .build();
        inventoryRepository.save(inv);
        auditService.log("STOCK_INITIALIZED", productId, "qty=" + quantity);
        return toDto(inv);
    }

    @Transactional
    public InventoryDto reserve(Long productId, int quantity) {
        applyChaosDelay("reserveStock");
        Inventory inv = locked(productId);
        if (!inv.canReserve(quantity)) {
            throw new InsufficientStockException(productId, inv.availableQuantity(), quantity);
        }
        inv.reserve(quantity);
        inventoryRepository.save(inv);
        auditService.log("STOCK_RESERVED", productId,
                "qty=" + quantity + " available=" + inv.availableQuantity());
        log.info("Stock reserved productId={} qty={} available={}", productId, quantity, inv.availableQuantity());
        return toDto(inv);
    }

    @Transactional
    public InventoryDto release(Long productId, int quantity) {
        Inventory inv = locked(productId);
        inv.release(quantity);
        inventoryRepository.save(inv);
        auditService.log("STOCK_RELEASED", productId, "qty=" + quantity);
        return toDto(inv);
    }

    @Transactional
    public InventoryDto deduct(Long productId, int quantity) {
        Inventory inv = locked(productId);
        inv.deduct(quantity);
        inventoryRepository.save(inv);
        auditService.log("STOCK_DEDUCTED", productId,
                "qty=" + quantity + " remaining=" + inv.availableQuantity());
        return toDto(inv);
    }

    @Transactional
    public InventoryDto addStock(Long productId, int quantity) {
        Inventory inv = locked(productId);
        inv.setQuantity(inv.getQuantity() + quantity);
        inventoryRepository.save(inv);
        auditService.log("STOCK_ADDED", productId, "added=" + quantity + " total=" + inv.getQuantity());
        return toDto(inv);
    }

    private Inventory find(Long productId) {
        return inventoryRepository.findByProductId(productId)
                .orElseThrow(() -> new NotFoundException("Inventory not found: " + productId));
    }

    private Inventory locked(Long productId) {
        return inventoryRepository.findByProductIdWithLock(productId)
                .orElseThrow(() -> new NotFoundException("Inventory not found: " + productId));
    }

    private void applyChaosDelay(String operation) {
        if (!chaosDelayEnabled) {
            return;
        }
        long jitter = chaosDelayJitterMs <= 0
                ? 0
                : ThreadLocalRandom.current().nextLong(chaosDelayJitterMs + 1);
        long delay = Math.max(0, chaosDelayFixedMs + jitter);
        if (delay == 0) {
            return;
        }
        log.info("Chaos delay operation={} delayMs={}", operation, delay);
        try {
            Thread.sleep(delay);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during chaos delay", ex);
        }
    }

    private InventoryDto toDto(Inventory inv) {
        return InventoryDto.builder()
                .id(inv.getId())
                .productId(inv.getProductId())
                .quantity(inv.getQuantity())
                .reserved(inv.getReserved())
                .available(inv.availableQuantity())
                .updatedAt(inv.getUpdatedAt())
                .build();
    }
}
