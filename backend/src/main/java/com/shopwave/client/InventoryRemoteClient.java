package com.shopwave.client;

import com.shopwave.client.dto.QuantityBody;
import com.shopwave.client.dto.RemoteInventoryDto;
import com.shopwave.exception.InsufficientStockException;
import com.shopwave.exception.InventoryRemoteException;
import com.shopwave.exception.NotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

/**
 * HTTP client — inventory-service ile iletişim.
 * Ağ hatası, timeout ve HTTP 4xx/5xx senaryoları burada gözlemlenir.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InventoryRemoteClient {

    private final RestClient inventoryRestClient;

    public RemoteInventoryDto getByProductId(Long productId) {
        return execute(() -> inventoryRestClient.get()
                .uri("/api/v1/inventory/products/{productId}", productId)
                .retrieve()
                .body(RemoteInventoryDto.class), "getInventory");
    }

    public List<RemoteInventoryDto> listAll() {
        return execute(() -> inventoryRestClient.get()
                .uri("/api/v1/inventory")
                .retrieve()
                .body(new ParameterizedTypeReference<List<RemoteInventoryDto>>() {}), "listInventory");
    }

    public List<RemoteInventoryDto> getLowStock(int threshold) {
        return execute(() -> inventoryRestClient.get()
                .uri(uriBuilder -> uriBuilder
                        .path("/api/v1/inventory/low-stock")
                        .queryParam("threshold", threshold)
                        .build())
                .retrieve()
                .body(new ParameterizedTypeReference<List<RemoteInventoryDto>>() {}), "lowStock");
    }

    public void initStock(Long productId, int quantity) {
        executeVoid(() -> inventoryRestClient.post()
                .uri("/api/v1/inventory/products/{productId}/init", productId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new QuantityBody(quantity))
                .retrieve()
                .toBodilessEntity(), "initStock");
    }

    public void reserve(Long productId, int quantity) {
        executeVoid(() -> inventoryRestClient.post()
                .uri("/api/v1/inventory/products/{productId}/reserve", productId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new QuantityBody(quantity))
                .retrieve()
                .toBodilessEntity(), "reserveStock");
    }

    public void release(Long productId, int quantity) {
        executeVoid(() -> inventoryRestClient.post()
                .uri("/api/v1/inventory/products/{productId}/release", productId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new QuantityBody(quantity))
                .retrieve()
                .toBodilessEntity(), "releaseStock");
    }

    public void deduct(Long productId, int quantity) {
        executeVoid(() -> inventoryRestClient.post()
                .uri("/api/v1/inventory/products/{productId}/deduct", productId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new QuantityBody(quantity))
                .retrieve()
                .toBodilessEntity(), "deductStock");
    }

    public void addStock(Long productId, int quantity) {
        executeVoid(() -> inventoryRestClient.post()
                .uri("/api/v1/inventory/products/{productId}/add", productId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new QuantityBody(quantity))
                .retrieve()
                .body(Map.class), "addStock");
    }

    private <T> T execute(SupplierWithException<T> call, String operation) {
        try {
            T result = call.get();
            if (result == null && operation.equals("getInventory")) {
                throw new NotFoundException("Inventory response empty");
            }
            return result;
        } catch (HttpClientErrorException.Conflict ex) {
            throw mapConflict(ex, operation);
        } catch (HttpClientErrorException.NotFound ex) {
            throw new NotFoundException("Inventory service: " + ex.getStatusCode() + " — " + ex.getResponseBodyAsString());
        } catch (HttpClientErrorException ex) {
            throw new InventoryRemoteException(
                    "Inventory service rejected %s: %s %s"
                            .formatted(operation, ex.getStatusCode(), ex.getResponseBodyAsString()), ex);
        } catch (HttpServerErrorException ex) {
            throw new InventoryRemoteException(
                    "Inventory service error on %s: %s".formatted(operation, ex.getStatusCode()), ex);
        } catch (ResourceAccessException ex) {
            throw new InventoryRemoteException(
                    "Inventory service unreachable on %s (network/timeout): %s"
                            .formatted(operation, ex.getMessage()), ex);
        } catch (InventoryRemoteException | InsufficientStockException | NotFoundException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new InventoryRemoteException("Inventory call failed: " + operation, ex);
        }
    }

    private void executeVoid(RunnableWithException call, String operation) {
        execute(() -> {
            call.run();
            return Boolean.TRUE;
        }, operation);
    }

    private RuntimeException mapConflict(HttpClientErrorException.Conflict ex, String operation) {
        String body = ex.getResponseBodyAsString();
        if (body != null && body.contains("Insufficient stock")) {
            return new InsufficientStockException(-1L, 0, 0);
        }
        return new InventoryRemoteException(
                "Inventory conflict on %s: %s".formatted(operation, body), ex);
    }

    @FunctionalInterface
    private interface SupplierWithException<T> {
        T get() throws Exception;
    }

    @FunctionalInterface
    private interface RunnableWithException {
        void run() throws Exception;
    }
}
