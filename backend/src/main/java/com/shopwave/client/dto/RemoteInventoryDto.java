package com.shopwave.client.dto;

import lombok.Data;

import java.time.OffsetDateTime;

@Data
public class RemoteInventoryDto {
    private Long id;
    private Long productId;
    private int quantity;
    private int reserved;
    private int available;
    private OffsetDateTime updatedAt;
}
