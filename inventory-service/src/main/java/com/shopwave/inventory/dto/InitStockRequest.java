package com.shopwave.inventory.dto;

import jakarta.validation.constraints.Min;
import lombok.Data;

@Data
public class InitStockRequest {
    @Min(0)
    private int quantity;
}
