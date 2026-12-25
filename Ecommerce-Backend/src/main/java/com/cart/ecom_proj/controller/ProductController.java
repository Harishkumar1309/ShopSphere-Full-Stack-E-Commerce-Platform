package com.cart.ecom_proj.controller;

import com.cart.ecom_proj.dto.ApiDtos.PageResponse;
import com.cart.ecom_proj.dto.ApiDtos.ProductRequest;
import com.cart.ecom_proj.dto.ApiDtos.ProductResponse;
import com.cart.ecom_proj.model.ProductImage;
import com.cart.ecom_proj.service.PaginationUtils;
import com.cart.ecom_proj.service.ProductService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Duration;

@RestController
@RequestMapping("/api")
public class ProductController {
    private static final CacheControl IMAGE_CACHE_CONTROL =
            CacheControl.maxAge(Duration.ofDays(1)).cachePublic();

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping("/products")
    public PageResponse<ProductResponse> getAllProducts(
            @RequestParam(required = false) String category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "id,asc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildProductPageable(page, size, sort);
        return productService.getProducts(category, pageable);
    }

    @GetMapping("/product/{id}")
    public ProductResponse getProduct(@PathVariable int id) {
        ProductResponse product = productService.getProductResponseById(id);
        if (product == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found.");
        }
        return product;
    }

    @PostMapping("/product")
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse addProduct(
            @Valid @RequestPart("product") ProductRequest product,
            @RequestPart("imageFile") MultipartFile imageFile
    ) throws IOException {
        return productService.addProduct(product, imageFile);
    }

    @GetMapping("/product/{productId}/image")
    public ResponseEntity<byte[]> getImageByProductId(
            @PathVariable int productId,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch
    ) {
        ProductImage productImage = productService.getProductImage(productId);
        if (productImage == null || productImage.getImageData() == null) {
            return ResponseEntity.notFound().build();
        }
        MediaType mediaType;
        try {
            if (productImage.getImageType() == null || productImage.getImageType().isBlank()) {
                return ResponseEntity.notFound().build();
            }
            mediaType = MediaType.parseMediaType(productImage.getImageType());
        } catch (IllegalArgumentException ignored) {
            return ResponseEntity.notFound().build();
        }

        String quotedEtag = "\"" + productImage.getEtag() + "\"";
        if (ifNoneMatch != null && ifNoneMatch.equals(quotedEtag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(IMAGE_CACHE_CONTROL)
                    .eTag(quotedEtag)
                    .build();
        }

        return ResponseEntity.ok()
                .contentType(mediaType)
                .cacheControl(IMAGE_CACHE_CONTROL)
                .eTag(quotedEtag)
                .header("X-Content-Type-Options", "nosniff")
                .body(productImage.getImageData());
    }

    @PutMapping("/product/{id}")
    public ProductResponse updateProduct(
            @PathVariable int id,
            @Valid @RequestPart("product") ProductRequest product,
            @RequestPart(value = "imageFile", required = false) MultipartFile imageFile
    ) throws IOException {
        ProductResponse updated = productService.updateProduct(id, product, imageFile);
        if (updated == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found.");
        }
        return updated;
    }

    @DeleteMapping("/product/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProduct(@PathVariable int id) {
        productService.deleteProduct(id);
    }

    @GetMapping("/products/search")
    public PageResponse<ProductResponse> searchProducts(
            @RequestParam String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "id,asc") String sort
    ) {
        Pageable pageable = PaginationUtils.buildProductPageable(page, size, sort);
        return productService.searchProducts(keyword.trim(), pageable);
    }
}
