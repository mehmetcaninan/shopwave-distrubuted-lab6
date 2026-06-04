package com.shopwave.service;

import com.shopwave.domain.*;
import com.shopwave.domain.Order.OrderStatus;
import com.shopwave.dto.OrderDto;
import com.shopwave.dto.OrderDto.OrderItemDto;
import com.shopwave.dto.PlaceOrderRequest;
import com.shopwave.exception.InvalidOrderStateException;
import com.shopwave.exception.InventoryRemoteException;
import com.shopwave.exception.NotFoundException;
import com.shopwave.exception.PartialOrderFailureException;
import com.shopwave.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * OrderService — sipariş iş akışının kalbi.
 *
 * LAB-6 (Dağıtık):
 *   Stok rezervasyonu inventory-service'e HTTP ile gider.
 *   Sipariş önce ayrı transaction'da kaydedilir; stok çağrısı başarısız olursa
 *   sipariş DB'de kalır → partial failure.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository         orderRepository;
    private final OrderPersistenceService orderPersistenceService;
    private final InventoryService        inventoryService;
    private final AuditService            auditService;

    @Transactional(readOnly = true)
    public OrderDto getById(Long id) {
        Order order = orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new NotFoundException("Order not found: " + id));
        return toDto(order);
    }

    @Transactional(readOnly = true)
    public OrderDto getByRef(String ref) {
        Order order = orderRepository.findByOrderRef(ref)
                .orElseThrow(() -> new NotFoundException("Order not found: " + ref));
        return toDto(order);
    }

    @Transactional(readOnly = true)
    public List<OrderDto> getByCustomer(Long customerId) {
        return orderRepository.findByCustomerIdOrderByCreatedAtDesc(customerId)
                .stream().map(this::toDto).toList();
    }

    /**
     * Sipariş ver — dağıtık akış:
     * 1) Sipariş kaydı (REQUIRES_NEW → commit)
     * 2) Her kalem için HTTP reserve
     * 3) Stok başarısız → sipariş kalır, PARTIAL_FAILURE audit + 409
     */
    public OrderDto placeOrder(PlaceOrderRequest req) {
        Order saved = orderPersistenceService.savePendingOrder(req);
        Order order = orderRepository.findByIdWithItems(saved.getId())
                .orElseThrow(() -> new NotFoundException("Order not found after save: " + saved.getId()));
        log.info("Order persisted before stock reservation ref={} id={}",
                order.getOrderRef(), order.getId());

        try {
            for (OrderItem item : order.getItems()) {
                inventoryService.reserve(item.getProduct().getId(), item.getQuantity());
            }
            auditService.log("ORDER_PLACED", "Order", order.getId(),
                    "ref=" + order.getOrderRef() + " total=" + order.getTotalAmount()
                            + " items=" + order.getItems().size() + " stockReserved=true");
            log.info("Order placed with remote stock reservation ref={}", order.getOrderRef());
            return getById(order.getId());
        } catch (Exception ex) {
            String reason = ex instanceof InventoryRemoteException
                    ? "inventory_unreachable_or_timeout"
                    : ex.getClass().getSimpleName() + ": " + ex.getMessage();
            auditService.log("PARTIAL_FAILURE", "Order", order.getId(),
                    "ref=" + order.getOrderRef() + " reason=" + reason
                            + " detail=order_saved_stock_not_reserved");
            log.error("Partial failure: order saved but stock reservation failed ref={} reason={}",
                    order.getOrderRef(), reason, ex);
            throw new PartialOrderFailureException(order.getId(), order.getOrderRef(), reason);
        }
    }

    @Transactional
    public OrderDto confirm(Long id) {
        Order order = getOrderForUpdate(id);
        requireStatus(order, OrderStatus.PENDING);
        order.setStatus(OrderStatus.CONFIRMED);
        orderRepository.save(order);
        auditService.log("ORDER_CONFIRMED", "Order", id, "ref=" + order.getOrderRef());
        return toDto(order);
    }

    @Transactional
    public OrderDto ship(Long id) {
        Order order = getOrderForUpdate(id);
        requireStatus(order, OrderStatus.CONFIRMED);
        order.setStatus(OrderStatus.SHIPPED);
        orderRepository.save(order);
        auditService.log("ORDER_SHIPPED", "Order", id, null);
        return toDto(order);
    }

    @Transactional
    public OrderDto deliver(Long id) {
        Order order = getOrderForUpdate(id);
        requireStatus(order, OrderStatus.SHIPPED);
        order.setStatus(OrderStatus.DELIVERED);
        orderRepository.save(order);

        for (OrderItem item : order.getItems()) {
            inventoryService.deduct(item.getProduct().getId(), item.getQuantity());
        }

        auditService.log("ORDER_DELIVERED", "Order", id, null);
        return toDto(order);
    }

    @Transactional
    public OrderDto cancel(Long id) {
        Order order = getOrderForUpdate(id);
        if (order.getStatus() == OrderStatus.SHIPPED || order.getStatus() == OrderStatus.DELIVERED) {
            throw new InvalidOrderStateException("Cannot cancel order in status: " + order.getStatus());
        }

        order.setStatus(OrderStatus.CANCELLED);
        orderRepository.save(order);

        for (OrderItem item : order.getItems()) {
            try {
                inventoryService.release(item.getProduct().getId(), item.getQuantity());
            } catch (Exception ex) {
                log.warn("Failed to release stock on cancel orderId={} productId={}: {}",
                        id, item.getProduct().getId(), ex.getMessage());
                auditService.log("STOCK_RELEASE_FAILED", "Order", id,
                        "productId=" + item.getProduct().getId() + " err=" + ex.getMessage());
            }
        }

        auditService.log("ORDER_CANCELLED", "Order", id, null);
        log.info("Order cancelled ref={}", order.getOrderRef());
        return toDto(order);
    }

    private Order getOrderForUpdate(Long id) {
        return orderRepository.findByIdWithItems(id)
                .orElseThrow(() -> new NotFoundException("Order not found: " + id));
    }

    private void requireStatus(Order order, OrderStatus expected) {
        if (order.getStatus() != expected) {
            throw new InvalidOrderStateException(
                    "Expected status %s but was %s".formatted(expected, order.getStatus()));
        }
    }

    OrderDto toDto(Order o) {
        List<OrderItemDto> items = o.getItems() == null ? List.of() :
                o.getItems().stream().map(i -> OrderItemDto.builder()
                        .productId(i.getProduct().getId())
                        .sku(i.getProduct().getSku())
                        .productName(i.getProduct().getName())
                        .quantity(i.getQuantity())
                        .unitPrice(i.getUnitPrice())
                        .lineTotal(i.lineTotal())
                        .build()).toList();

        return OrderDto.builder()
                .id(o.getId())
                .orderRef(o.getOrderRef())
                .customerId(o.getCustomer().getId())
                .customerName(o.getCustomer().getFullName())
                .status(o.getStatus())
                .totalAmount(o.getTotalAmount())
                .shippingAddress(o.getShippingAddress())
                .items(items)
                .createdAt(o.getCreatedAt())
                .updatedAt(o.getUpdatedAt())
                .build();
    }
}
