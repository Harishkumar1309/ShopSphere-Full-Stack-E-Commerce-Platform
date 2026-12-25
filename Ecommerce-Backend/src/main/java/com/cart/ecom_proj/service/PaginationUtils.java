package com.cart.ecom_proj.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

public final class PaginationUtils {
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 100;

    private static final Set<String> ALLOWED_PRODUCT_SORT_FIELDS = Set.of(
            "id", "name", "brand", "category", "price", "releaseDate", "stockQuantity"
    );

    private PaginationUtils() {
    }

    public static Pageable buildPageable(int page, int size, Sort sort) {
        validatePageAndSize(page, size);
        return PageRequest.of(page, size, sort);
    }

    public static Pageable buildProductPageable(int page, int size, String sortParam) {
        validatePageAndSize(page, size);
        Sort sort = parseProductSort(sortParam);
        return PageRequest.of(page, size, sort);
    }

    private static void validatePageAndSize(int page, int size) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page index must be 0 or greater.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Page size must be between 1 and " + MAX_PAGE_SIZE + "."
            );
        }
    }

    private static Sort parseProductSort(String sortParam) {
        if (sortParam == null || sortParam.isBlank()) {
            return Sort.by(Sort.Order.asc("id"));
        }
        String[] parts = sortParam.split(",");
        String field = parts[0].trim();
        if (!ALLOWED_PRODUCT_SORT_FIELDS.contains(field)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported sort field.");
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length > 1) {
            String rawDir = parts[1].trim();
            if ("desc".equalsIgnoreCase(rawDir)) {
                direction = Sort.Direction.DESC;
            } else if (!"asc".equalsIgnoreCase(rawDir)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sort direction must be 'asc' or 'desc'.");
            }
        }
        Sort primary = Sort.by(new Sort.Order(direction, field));
        return "id".equals(field) ? primary : primary.and(Sort.by(Sort.Order.asc("id")));
    }
}
