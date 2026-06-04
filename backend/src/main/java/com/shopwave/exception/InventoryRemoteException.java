package com.shopwave.exception;

public class InventoryRemoteException extends RuntimeException {
    public InventoryRemoteException(String message) {
        super(message);
    }

    public InventoryRemoteException(String message, Throwable cause) {
        super(message, cause);
    }
}
