package com.shopwave.service;

import com.shopwave.domain.Category;
import com.shopwave.domain.Product;
import com.shopwave.dto.ProductDto;
import com.shopwave.exception.InventoryRemoteException;
import com.shopwave.exception.NotFoundException;
import com.shopwave.repository.CategoryRepository;
import com.shopwave.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository  productRepository;
    private final CategoryRepository categoryRepository;
    private final InventoryService   inventoryService;
    private final AuditService       auditService;

    @Transactional(readOnly = true)
    public List<ProductDto> listAll() {
        Map<Long, Integer> stockByProduct = inventoryService.getAvailableByProductIds();
        return productRepository.findAllActive()
                .stream()
                .map(p -> toDto(p, stockByProduct.get(p.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public ProductDto getById(Long id) {
        Product p = productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Product not found: " + id));
        return toDto(p, fetchAvailableStock(id));
    }

    @Transactional(readOnly = true)
    public ProductDto getBySku(String sku) {
        Product p = productRepository.findBySku(sku)
                .orElseThrow(() -> new NotFoundException("Product not found: " + sku));
        return toDto(p, fetchAvailableStock(p.getId()));
    }

    @Transactional(readOnly = true)
    public List<ProductDto> listByCategory(Long categoryId) {
        return productRepository.findByCategoryIdAndActiveTrue(categoryId)
                .stream()
                .map(p -> toDto(p, fetchAvailableStock(p.getId())))
                .toList();
    }

    @Transactional
    public ProductDto create(String sku, String name, String description,
                             BigDecimal price, Long categoryId, int initialStock) {
        if (productRepository.findBySku(sku).isPresent()) {
            throw new IllegalArgumentException("SKU already exists: " + sku);
        }

        Category category = categoryId != null
                ? categoryRepository.findById(categoryId)
                    .orElseThrow(() -> new NotFoundException("Category not found: " + categoryId))
                : null;

        Product product = Product.builder()
                .sku(sku).name(name).description(description)
                .price(price).category(category).active(true)
                .build();
        productRepository.save(product);

        try {
            inventoryService.initStock(product.getId(), initialStock);
        } catch (InventoryRemoteException ex) {
            log.error("Product created in catalog but inventory init failed productId={}", product.getId(), ex);
            auditService.log("PARTIAL_FAILURE", "Product", product.getId(),
                    "sku=" + sku + " detail=product_saved_stock_not_initialized err=" + ex.getMessage());
            throw ex;
        }

        auditService.log("PRODUCT_CREATED", "Product", product.getId(),
                "sku=" + sku + " stock=" + initialStock);
        log.info("Product created sku={} id={}", sku, product.getId());
        return toDto(product, initialStock);
    }

    @Transactional
    public ProductDto updatePrice(Long id, BigDecimal newPrice) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Product not found: " + id));

        BigDecimal oldPrice = product.getPrice();
        product.setPrice(newPrice);
        productRepository.save(product);

        auditService.log("PRODUCT_PRICE_UPDATED", "Product", id,
                "old=" + oldPrice + " new=" + newPrice);
        return toDto(product, fetchAvailableStock(id));
    }

    @Transactional
    public void deactivate(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Product not found: " + id));
        product.setActive(false);
        productRepository.save(product);
        auditService.log("PRODUCT_DEACTIVATED", "Product", id, null);
    }

    private Integer fetchAvailableStock(Long productId) {
        try {
            return inventoryService.getAvailableQuantity(productId);
        } catch (Exception ex) {
            log.warn("Could not fetch stock for productId={}: {}", productId, ex.getMessage());
            return null;
        }
    }

    ProductDto toDto(Product p, Integer available) {
        return ProductDto.builder()
                .id(p.getId())
                .sku(p.getSku())
                .name(p.getName())
                .description(p.getDescription())
                .price(p.getPrice())
                .categoryName(p.getCategory() != null ? p.getCategory().getName() : null)
                .active(p.isActive())
                .availableStock(available)
                .createdAt(p.getCreatedAt())
                .build();
    }
}
