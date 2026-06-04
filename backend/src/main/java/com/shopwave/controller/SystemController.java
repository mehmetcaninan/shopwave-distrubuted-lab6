package com.shopwave.controller;

import com.shopwave.client.InventoryRemoteClient;
import com.shopwave.domain.AuditLog;
import com.shopwave.dto.AuditLogDto;
import com.shopwave.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class SystemController {

    private final AuditService auditService;
    private final InventoryRemoteClient inventoryRemoteClient;

    @Value("${shopwave.inventory.base-url:http://localhost:8081}")
    private String inventoryBaseUrl;

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("service", "shopwave-monolith");
        body.put("architecture", "distributed-inventory");
        body.put("inventoryServiceUrl", inventoryBaseUrl);
        body.put("timestamp", Instant.now().toString());
        try {
            inventoryRemoteClient.listAll();
            body.put("inventoryService", "REACHABLE");
        } catch (Exception ex) {
            body.put("inventoryService", "UNREACHABLE");
            body.put("inventoryError", ex.getMessage());
        }
        return body;
    }

    @GetMapping("/api/v1/audit")
    public List<AuditLogDto> recentAuditLogs() {
        return auditService.getRecent().stream().map(this::toAuditDto).toList();
    }

    @GetMapping("/api/v1/audit/{aggregate}/{id}")
    public List<AuditLogDto> auditByAggregate(@PathVariable String aggregate,
                                              @PathVariable Long id) {
        return auditService.getByAggregate(aggregate, id).stream().map(this::toAuditDto).toList();
    }

    private AuditLogDto toAuditDto(AuditLog log) {
        return AuditLogDto.builder()
                .id(log.getId())
                .eventType(log.getEventType())
                .aggregate(log.getAggregate())
                .aggregateId(log.getAggregateId())
                .payload(log.getPayload())
                .createdAt(log.getCreatedAt())
                .build();
    }
}
