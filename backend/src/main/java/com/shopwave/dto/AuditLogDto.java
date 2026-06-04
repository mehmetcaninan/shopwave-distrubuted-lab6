package com.shopwave.dto;

import lombok.Builder;
import lombok.Data;

import java.time.OffsetDateTime;

@Data
@Builder
public class AuditLogDto {
    private Long id;
    private String eventType;
    private String aggregate;
    private Long aggregateId;
    private String payload;
    private OffsetDateTime createdAt;
}
