package com.shopwave.controller;

import com.shopwave.domain.Customer;
import com.shopwave.dto.CustomerDto;
import com.shopwave.exception.NotFoundException;
import com.shopwave.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/customers")
@RequiredArgsConstructor
public class CustomerController {

    private final CustomerRepository customerRepository;

    @GetMapping
    public List<CustomerDto> list() {
        return customerRepository.findAll().stream().map(this::toDto).toList();
    }

    @GetMapping("/{id}")
    public CustomerDto getById(@PathVariable Long id) {
        Customer customer = customerRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Customer not found: " + id));
        return toDto(customer);
    }

    private CustomerDto toDto(Customer c) {
        return CustomerDto.builder()
                .id(c.getId())
                .email(c.getEmail())
                .fullName(c.getFullName())
                .phone(c.getPhone())
                .build();
    }
}
