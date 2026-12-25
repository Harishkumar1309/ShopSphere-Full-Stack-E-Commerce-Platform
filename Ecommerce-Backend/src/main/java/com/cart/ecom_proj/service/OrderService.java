package com.cart.ecom_proj.service;

import com.cart.ecom_proj.dto.ApiDtos.CheckoutRequest;
import com.cart.ecom_proj.dto.ApiDtos.OrderLineView;
import com.cart.ecom_proj.dto.ApiDtos.OrderView;
import com.cart.ecom_proj.dto.ApiDtos.PageResponse;
import com.cart.ecom_proj.model.CustomerAccount;
import com.cart.ecom_proj.model.CustomerAddress;
import com.cart.ecom_proj.model.CustomerOrder;
import com.cart.ecom_proj.model.OrderLine;
import com.cart.ecom_proj.model.OrderStatus;
import com.cart.ecom_proj.model.Product;
import com.cart.ecom_proj.repo.CustomerAddressRepo;
import com.cart.ecom_proj.repo.CustomerOrderRepo;
import com.cart.ecom_proj.repo.ProductRepo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class OrderService {
    private final CustomerOrderRepo orderRepo;
    private final CustomerAddressRepo addressRepo;
    private final ProductRepo productRepo;

    public OrderService(
            CustomerOrderRepo orderRepo,
            CustomerAddressRepo addressRepo,
            ProductRepo productRepo
    ) {
        this.orderRepo = orderRepo;
        this.addressRepo = addressRepo;
        this.productRepo = productRepo;
    }

    @Transactional
    public OrderView placeOrder(CustomerAccount account, CheckoutRequest request) {
        if (request.items() == null || request.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cart is empty.");
        }

        CustomerAddress address = addressRepo.findByIdAndAccount_Id(request.addressId(), account.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery address not found."));
        Set<Integer> productIds = new HashSet<>();
        for (var item : request.items()) {
            if (item == null || item.productId() == null || item.productId() < 1
                    || item.quantity() == null || item.quantity() < 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid cart item.");
            }
            if (!productIds.add(item.productId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate cart item.");
            }
        }

        List<Integer> sortedIds = productIds.stream().sorted().toList();
        Map<Integer, Product> productsById = new HashMap<>();
        for (Integer productId : sortedIds) {
            Product product = productRepo.findByIdForUpdate(productId).orElseThrow(
                    () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "A product in your cart no longer exists.")
            );
            productsById.put(productId, product);
        }

        CustomerOrder order = new CustomerOrder();
        order.setAccount(account);
        applyDeliveryAddress(order, address);
        BigDecimal total = BigDecimal.ZERO;
        List<Product> productsToSave = new ArrayList<>();

        for (var item : request.items()) {
            Product product = productsById.get(item.productId());
            if (!product.isProductAvailable() || product.getStockQuantity() < item.quantity()) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        product.getName() + " no longer has enough stock."
                );
            }

            OrderLine line = new OrderLine();
            line.setOrder(order);
            line.setProductId(product.getId());
            line.setProduct(product);
            line.setProductName(product.getName());
            line.setQuantity(item.quantity());
            line.setUnitPrice(product.getPrice());
            order.getItems().add(line);
            total = total.add(product.getPrice().multiply(BigDecimal.valueOf(item.quantity())));

            product.setStockQuantity(product.getStockQuantity() - item.quantity());
            if (product.getStockQuantity() == 0) {
                product.setProductAvailable(false);
            }
            productsToSave.add(product);
        }

        order.setTotal(total);
        productRepo.saveAll(productsToSave);
        return toView(orderRepo.save(order), false);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderView> ownOrders(CustomerAccount account, Pageable pageable) {
        Page<Long> idPage = orderRepo.findOrderIdsByAccountIdOrderedByCreatedAtDesc(account.getId(), pageable);
        List<OrderView> content = loadOrdersPreservingOrder(idPage.getContent(), false);
        return new PageResponse<>(
                content,
                idPage.getNumber(),
                idPage.getSize(),
                idPage.getTotalElements(),
                idPage.getTotalPages(),
                idPage.isFirst(),
                idPage.isLast()
        );
    }

    @Transactional(readOnly = true)
    public OrderView ownOrder(CustomerAccount account, Long orderId) {
        CustomerOrder order = orderRepo.findByIdAndAccount_Id(orderId, account.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found."));
        return toView(order, false);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderView> allOrders(Pageable pageable) {
        Page<Long> idPage = orderRepo.findOrderIdsOrderedByCreatedAtDesc(pageable);
        List<OrderView> content = loadOrdersPreservingOrder(idPage.getContent(), true);
        return new PageResponse<>(
                content,
                idPage.getNumber(),
                idPage.getSize(),
                idPage.getTotalElements(),
                idPage.getTotalPages(),
                idPage.isFirst(),
                idPage.isLast()
        );
    }

    @Transactional(readOnly = true)
    public List<OrderView> recentOrders(int limit) {
        Page<Long> idPage = orderRepo.findOrderIdsOrderedByCreatedAtDesc(PageRequest.of(0, limit));
        return loadOrdersPreservingOrder(idPage.getContent(), true);
    }

    private List<OrderView> loadOrdersPreservingOrder(List<Long> orderedIds, boolean includeCustomer) {
        if (orderedIds.isEmpty()) {
            return List.of();
        }
        Map<Long, CustomerOrder> byId = orderRepo.findByIdIn(orderedIds).stream()
                .collect(Collectors.toMap(CustomerOrder::getId, Function.identity()));
        List<OrderView> views = new ArrayList<>(orderedIds.size());
        for (Long id : orderedIds) {
            CustomerOrder order = byId.get(id);
            if (order != null) {
                views.add(toView(order, includeCustomer));
            }
        }
        return views;
    }

    @Transactional(readOnly = true)
    public List<OrderView> ordersForAccount(Long accountId) {
        return orderRepo.findByAccount_IdOrderByCreatedAtDesc(accountId)
                .stream().map(order -> toView(order, true)).toList();
    }

    @Transactional
    public OrderView updateStatus(Long orderId, OrderStatus nextStatus) {
        // Lock the order row first, then product rows in ascending ID order to avoid deadlocks.
        CustomerOrder order = orderRepo.findByIdForUpdate(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found."));
        OrderStatus currentStatus = order.getStatus();
        if (!isAllowedTransition(currentStatus, nextStatus)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Order cannot move from " + currentStatus + " to " + nextStatus + "."
            );
        }
        if (nextStatus == OrderStatus.CANCELLED) {
            restoreInventory(order);
        }
        order.setStatus(nextStatus);
        return toView(orderRepo.saveAndFlush(order), true);
    }

    private void restoreInventory(CustomerOrder order) {
        Map<Integer, Integer> quantitiesByProductId = new HashMap<>();
        for (OrderLine item : order.getItems()) {
            quantitiesByProductId.merge(item.getProductId(), item.getQuantity(), Integer::sum);
        }
        List<Integer> productIds = quantitiesByProductId.keySet().stream()
                .sorted()
                .toList();
        for (Integer productId : productIds) {
            int quantityToRestore = quantitiesByProductId.get(productId);
            productRepo.findByIdForUpdate(productId).ifPresent(product -> {
                int updatedStock = product.getStockQuantity() + quantityToRestore;
                product.setStockQuantity(updatedStock);
                // Preserve hidden/discontinued visibility; only re-enable active items when stock returns.
                if (product.isActive() && updatedStock > 0) {
                    product.setProductAvailable(true);
                }
                productRepo.save(product);
            });
        }
    }

    private static boolean isAllowedTransition(OrderStatus current, OrderStatus next) {
        return switch (current) {
            case PENDING -> next == OrderStatus.CONFIRMED || next == OrderStatus.CANCELLED;
            case CONFIRMED -> next == OrderStatus.PROCESSING || next == OrderStatus.CANCELLED;
            case PROCESSING -> next == OrderStatus.SHIPPED || next == OrderStatus.CANCELLED;
            case SHIPPED -> next == OrderStatus.DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
    }

    private static void applyDeliveryAddress(CustomerOrder order, CustomerAddress address) {
        order.setRecipientName(address.getRecipientName());
        order.setDeliveryPhone(address.getPhone());
        order.setDeliveryLine1(address.getLine1());
        order.setDeliveryLine2(address.getLine2());
        order.setDeliveryCity(address.getCity());
        order.setDeliveryRegion(address.getRegion());
        order.setDeliveryPostalCode(address.getPostalCode());
        order.setDeliveryCountry(address.getCountry());
    }

    public static OrderView toView(CustomerOrder order, boolean includeCustomer) {
        List<OrderLineView> items = order.getItems().stream()
                .map(line -> new OrderLineView(
                        line.getProductId(),
                        line.getProductName(),
                        line.getQuantity(),
                        line.getUnitPrice()
                ))
                .toList();
        return new OrderView(
                order.getId(),
                order.getStatus(),
                order.getTotal(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getRecipientName(),
                order.getDeliveryPhone(),
                order.getDeliveryLine1(),
                order.getDeliveryLine2(),
                order.getDeliveryCity(),
                order.getDeliveryRegion(),
                order.getDeliveryPostalCode(),
                order.getDeliveryCountry(),
                includeCustomer ? order.getAccount().getFullName() : null,
                includeCustomer ? order.getAccount().getEmail() : null,
                items
        );
    }
}
