package com.shopwave.inventory.dto;

import jakarta.validation.constraints.Positive;
import lombok.Data;

@Data
public class QuantityRequest {
    @Positive
    private int quantity;
}
