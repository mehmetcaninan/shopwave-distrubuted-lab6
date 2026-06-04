package com.shopwave.inventory.service;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class InventoryAuditService {

    private final EntityManager entityManager;

    @Transactional
    public void log(String eventType, Long productId, String payload) {
        entityManager.createNativeQuery(
                        "INSERT INTO inventory_audit (event_type, product_id, payload) VALUES (?, ?, ?)")
                .setParameter(1, eventType)
                .setParameter(2, productId)
                .setParameter(3, payload)
                .executeUpdate();
    }
}
