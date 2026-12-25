package com.cart.ecom_proj.dto;

import com.cart.ecom_proj.model.AccountRole;
import com.cart.ecom_proj.model.OrderStatus;
import com.cart.ecom_proj.model.CheckoutItemRequest;
import com.cart.ecom_proj.validation.BcryptPassword;
import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class ApiDtos {
    private ApiDtos() {
    }

    public record PageResponse<T>(
            List<T> content,
            int page,
            int size,
            long totalElements,
            int totalPages,
            boolean first,
            boolean last
    ) {
        public static <T> PageResponse<T> from(Page<T> pageData) {
            return new PageResponse<>(
                    pageData.getContent(),
                    pageData.getNumber(),
                    pageData.getSize(),
                    pageData.getTotalElements(),
                    pageData.getTotalPages(),
                    pageData.isFirst(),
                    pageData.isLast()
            );
        }

        public static <T> PageResponse<T> empty(int page, int size) {
            return new PageResponse<>(List.of(), page, size, 0L, 0, page == 0, true);
        }
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 120) String fullName,
            @NotBlank @Email @Size(max = 254) String email,
            @BcryptPassword String password
    ) {
    }

    public record LoginRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank String password
    ) {
    }

    public record UserView(Long id, String fullName, String email, String phone, AccountRole role, boolean enabled) {
    }

    public record ProfileUpdateRequest(
            @NotBlank @Size(max = 120) String fullName,
            @Size(max = 40) String phone
    ) {
    }

    public record PasswordUpdateRequest(
            @NotBlank String currentPassword,
            @BcryptPassword String newPassword
    ) {
    }

    public record AddressRequest(
            @NotBlank @Size(max = 60) String label,
            @NotBlank @Size(max = 120) String recipientName,
            @NotBlank @Size(max = 40) String phone,
            @NotBlank @Size(max = 200) String line1,
            @Size(max = 200) String line2,
            @NotBlank @Size(max = 100) String city,
            @NotBlank @Size(max = 100) String region,
            @NotBlank @Size(max = 20) String postalCode,
            @NotBlank @Size(max = 80) String country,
            boolean defaultAddress
    ) {
    }

    public record AddressView(
            Long id,
            String label,
            String recipientName,
            String phone,
            String line1,
            String line2,
            String city,
            String region,
            String postalCode,
            String country,
            boolean defaultAddress
    ) {
    }

    public record CheckoutRequest(
            @NotNull Long addressId,
            @NotNull @Size(min = 1, max = 100) List<@NotNull @Valid CheckoutItemRequest> items
    ) {
    }

    public record OrderLineView(Integer productId, String productName, Integer quantity, BigDecimal unitPrice) {
    }

    public record OrderView(
            Long id,
            OrderStatus status,
            BigDecimal total,
            Instant createdAt,
            Instant updatedAt,
            String recipientName,
            String deliveryPhone,
            String deliveryLine1,
            String deliveryLine2,
            String deliveryCity,
            String deliveryRegion,
            String deliveryPostalCode,
            String deliveryCountry,
            String customerName,
            String customerEmail,
            List<OrderLineView> items
    ) {
    }

    public record OrderStatusRequest(@NotNull OrderStatus status) {
    }

    public record CategoryRequest(@NotBlank @Size(max = 80) String name) {
    }

    public record CategoryView(Long id, String name) {
    }

    public record StockUpdateRequest(@NotNull @Min(0) Integer stockQuantity, boolean productAvailable) {
    }

    public record ProductRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 100) String model,
            @NotBlank @Size(max = 100) String brand,
            @NotBlank @Size(max = 1000) String description,
            @NotBlank @Size(max = 80) String category,
            @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal price,
            @NotNull @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate releaseDate,
            @Min(0) Integer stockQuantity,
            Boolean productAvailable,
            @NotNull @Size(min = 1) Map<String, Object> specifications
    ) {
    }

    public record ProductResponse(
            int id,
            String name,
            String model,
            String description,
            String brand,
            BigDecimal price,
            String category,
            Map<String, Object> specifications,
            @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate releaseDate,
            boolean productAvailable,
            int stockQuantity,
            String imageName,
            String imageType
    ) {
    }

    public record CustomerView(
            Long id,
            String fullName,
            String email,
            String phone,
            boolean enabled,
            Instant createdAt,
            long orderCount
    ) {
    }

    public record CustomerDetailView(
            UserView customer,
            List<AddressView> addresses,
            List<OrderView> orders
    ) {
    }

    public record DashboardView(
            long totalCustomers,
            long totalProducts,
            long totalOrders,
            BigDecimal revenue,
            long pendingOrders,
            long deliveredOrders,
            long lowStockProducts,
            List<OrderView> recentOrders
    ) {
    }
}
