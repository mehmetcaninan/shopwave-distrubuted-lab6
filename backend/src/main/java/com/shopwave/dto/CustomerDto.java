package com.shopwave.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class CustomerDto {
    private Long id;
    private String email;
    private String fullName;
    private String phone;
}
