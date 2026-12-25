package com.cart.ecom_proj;

import com.cart.ecom_proj.dto.ApiDtos.CheckoutRequest;
import com.cart.ecom_proj.dto.ApiDtos.OrderView;
import com.cart.ecom_proj.dto.ApiDtos.ProductRequest;
import com.cart.ecom_proj.model.AccountRole;
import com.cart.ecom_proj.model.CheckoutItemRequest;
import com.cart.ecom_proj.model.CustomerAccount;
import com.cart.ecom_proj.model.CustomerAddress;
import com.cart.ecom_proj.model.OrderStatus;
import com.cart.ecom_proj.model.Product;
import com.cart.ecom_proj.repo.CustomerAccountRepo;
import com.cart.ecom_proj.repo.CustomerAddressRepo;
import com.cart.ecom_proj.repo.CustomerOrderRepo;
import com.cart.ecom_proj.repo.ProductRepo;
import com.cart.ecom_proj.service.OrderService;
import com.cart.ecom_proj.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class ConcurrencyIntegrationTests {

    @Autowired
    private ProductRepo productRepo;

    @Autowired
    private ProductService productService;

    @Autowired
    private OrderService orderService;

    @Autowired
    private CustomerAccountRepo accountRepo;

    @Autowired
    private CustomerAddressRepo addressRepo;

    @Autowired
    private CustomerOrderRepo orderRepo;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void concurrentMetadataUpdateDoesNotOverwriteCheckoutStockDeduction() throws Exception {
        Product target = productRepo.findAll().stream()
                .filter(p -> p.isProductAvailable() && p.getStockQuantity() >= 5)
                .findFirst()
                .orElseThrow();
        int initialStock = target.getStockQuantity();
        CustomerAccount customer = createCustomer();
        CustomerAddress address = createAddress(customer);

        ProductRequest staleMetadata = new ProductRequest(
                target.getName() + " Updated",
                target.getModel(),
                target.getBrand(),
                "Updated concurrently during checkout.",
                target.getCategory(),
                BigDecimal.valueOf(12345.00),
                target.getReleaseDate() != null ? target.getReleaseDate() : LocalDate.of(2025, 1, 1),
                // Deliberately send stale stockQuantity and productAvailable values.
                initialStock + 50,
                false,
                Map.of("size", "Standard", "color", "Black", "features", List.of("Updated"))
        );

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> checkoutFuture = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                orderService.placeOrder(customer, new CheckoutRequest(
                        address.getId(),
                        List.of(new CheckoutItemRequest(target.getId(), 3))
                ));
                return null;
            });

            Future<?> updateFuture = executor.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                productService.updateProduct(target.getId(), staleMetadata, null);
                return null;
            });

            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            checkoutFuture.get(10, TimeUnit.SECONDS);
            updateFuture.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        Product reloaded = productRepo.findById(target.getId()).orElseThrow();
        assertEquals(initialStock - 3, reloaded.getStockQuantity());
        assertEquals(target.getName() + " Updated", reloaded.getName());
        assertTrue(reloaded.isProductAvailable());
    }

    @Test
    void concurrentOrderCancellationsRestoreInventoryExactlyOnce() throws Exception {
        Product target = productRepo.findAll().stream()
                .filter(p -> p.isProductAvailable() && p.getStockQuantity() >= 4)
                .findFirst()
                .orElseThrow();
        int initialStock = target.getStockQuantity();
        CustomerAccount customer = createCustomer();
        CustomerAddress address = createAddress(customer);

        OrderView order = orderService.placeOrder(customer, new CheckoutRequest(
                address.getId(),
                List.of(new CheckoutItemRequest(target.getId(), 2))
        ));
        assertEquals(initialStock - 2, productRepo.findById(target.getId()).orElseThrow().getStockQuantity());

        AtomicInteger successes = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Runnable cancelTask = () -> {
                ready.countDown();
                try {
                    start.await(5, TimeUnit.SECONDS);
                    orderService.updateStatus(order.id(), OrderStatus.CANCELLED);
                    successes.incrementAndGet();
                } catch (ResponseStatusException ex) {
                    if (ex.getStatusCode().value() == HttpStatus.CONFLICT.value()) {
                        conflicts.incrementAndGet();
                    } else {
                        throw ex;
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(ex);
                }
            };

            Future<?> first = executor.submit(cancelTask);
            Future<?> second = executor.submit(cancelTask);
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertEquals(1, successes.get());
        assertEquals(1, conflicts.get());
        assertEquals(OrderStatus.CANCELLED, orderRepo.findById(order.id()).orElseThrow().getStatus());
        assertEquals(initialStock, productRepo.findById(target.getId()).orElseThrow().getStockQuantity());
    }

    private CustomerAccount createCustomer() {
        CustomerAccount account = new CustomerAccount();
        account.setFullName("Concurrency Test Customer");
        account.setEmail(UUID.randomUUID() + "@example.test");
        account.setPasswordHash(passwordEncoder.encode("SecurePassphrase123!"));
        account.setRole(AccountRole.CUSTOMER);
        account.setEnabled(true);
        return accountRepo.save(account);
    }

    private CustomerAddress createAddress(CustomerAccount account) {
        CustomerAddress address = new CustomerAddress();
        address.setAccount(account);
        address.setLabel("Home");
        address.setRecipientName("Test Recipient");
        address.setPhone("5550100");
        address.setLine1("100 Test Lane");
        address.setCity("Pune");
        address.setRegion("Maharashtra");
        address.setPostalCode("411001");
        address.setCountry("India");
        address.setDefaultAddress(true);
        return addressRepo.save(address);
    }
}
