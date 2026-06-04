package com.shopwave.service;

import com.shopwave.domain.*;
import com.shopwave.domain.Order.OrderStatus;
import com.shopwave.dto.PlaceOrderRequest;
import com.shopwave.exception.NotFoundException;
import com.shopwave.repository.CustomerRepository;
import com.shopwave.repository.OrderRepository;
import com.shopwave.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.UUID;

/**
 * Siparişi ayrı transaction'da kaydeder — stok HTTP çağrısı başarısız olsa bile
 * sipariş DB'de kalır (partial failure gözlemi).
 */
@Service
@RequiredArgsConstructor
public class OrderPersistenceService {

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Order savePendingOrder(PlaceOrderRequest req) {
        Customer customer = customerRepository.findById(req.getCustomerId())
                .orElseThrow(() -> new NotFoundException("Customer not found: " + req.getCustomerId()));

        Order order = Order.builder()
                .orderRef(generateOrderRef())
                .customer(customer)
                .status(OrderStatus.PENDING)
                .shippingAddress(req.getShippingAddress())
                .items(new ArrayList<>())
                .build();

        for (PlaceOrderRequest.OrderItemRequest itemReq : req.getItems()) {
            Product product = productRepository.findById(itemReq.getProductId())
                    .orElseThrow(() -> new NotFoundException("Product not found: " + itemReq.getProductId()));

            if (!product.isActive()) {
                throw new IllegalArgumentException("Product is not active: " + product.getSku());
            }

            OrderItem item = OrderItem.builder()
                    .order(order)
                    .product(product)
                    .quantity(itemReq.getQuantity())
                    .unitPrice(product.getPrice())
                    .build();
            order.getItems().add(item);
        }

        order.recalculateTotal();
        return orderRepository.save(order);
    }

    private String generateOrderRef() {
        return "ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }
}
