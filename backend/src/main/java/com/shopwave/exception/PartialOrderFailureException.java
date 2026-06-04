package com.shopwave.exception;

public class PartialOrderFailureException extends RuntimeException {
    private final Long orderId;
    private final String orderRef;

    public PartialOrderFailureException(Long orderId, String orderRef, String detail) {
        super("Order saved but stock reservation failed: orderId=%d ref=%s — %s"
                .formatted(orderId, orderRef, detail));
        this.orderId = orderId;
        this.orderRef = orderRef;
    }

    public Long getOrderId() {
        return orderId;
    }

    public String getOrderRef() {
        return orderRef;
    }
}
