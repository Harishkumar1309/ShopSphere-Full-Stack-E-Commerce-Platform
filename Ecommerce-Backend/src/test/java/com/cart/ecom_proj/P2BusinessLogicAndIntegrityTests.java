package com.cart.ecom_proj;

import com.cart.ecom_proj.model.AccountRole;
import com.cart.ecom_proj.model.CustomerAccount;
import com.cart.ecom_proj.model.CustomerAddress;
import com.cart.ecom_proj.model.CustomerOrder;
import com.cart.ecom_proj.model.OrderLine;
import com.cart.ecom_proj.model.OrderStatus;
import com.cart.ecom_proj.model.Product;
import com.cart.ecom_proj.model.ProductImage;
import com.cart.ecom_proj.repo.CategoryRepo;
import com.cart.ecom_proj.repo.CustomerAccountRepo;
import com.cart.ecom_proj.repo.CustomerAddressRepo;
import com.cart.ecom_proj.repo.CustomerOrderRepo;
import com.cart.ecom_proj.repo.OrderLineRepo;
import com.cart.ecom_proj.repo.ProductImageRepo;
import com.cart.ecom_proj.repo.ProductRepo;
import com.cart.ecom_proj.security.AuthRateLimiter;
import com.cart.ecom_proj.service.OrderService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class P2BusinessLogicAndIntegrityTests {
    private static final String PASSWORD = "SecurePassphrase123!";
    private static final byte[] TINY_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
    );
    // Minimal valid JPEG SOI + APP0 header magic bytes.
    private static final byte[] TINY_JPEG = new byte[]{
            (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10,
            'J', 'F', 'I', 'F', 0x00, 0x01, 0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            (byte) 0xFF, (byte) 0xD9
    };

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ProductRepo productRepo;

    @Autowired
    private ProductImageRepo productImageRepo;

    @Autowired
    private CategoryRepo categoryRepo;

    @Autowired
    private CustomerAccountRepo accountRepo;

    @Autowired
    private CustomerAddressRepo addressRepo;

    @Autowired
    private CustomerOrderRepo orderRepo;

    @Autowired
    private OrderLineRepo orderLineRepo;

    @Autowired
    private OrderService orderService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthRateLimiter authRateLimiter;

    @BeforeEach
    void setUp() {
        authRateLimiter.clear();
    }

    @Test
    void foreignKeysEnforceIntegrityAndPreserveDeliveredOrderSnapshots() throws Exception {
        // Every seeded product must be linked to a real category_id foreign key.
        Integer unlinked = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM product WHERE category_id IS NULL", Integer.class
        );
        assertEquals(0, unlinked);

        // Inserting a product with a bogus category_id must fail at the database FK level.
        assertThrows(DataIntegrityViolationException.class, () -> jdbcTemplate.update(
                "INSERT INTO product (name, model, description, brand, price, category, category_id, release_date, product_available, active, stock_quantity) "
                        + "VALUES ('Bad', 'M1', 'Desc', 'Brand', 100.00, 'Ghost', 999999, '2025-01-01', TRUE, TRUE, 1)"
        ));

        MockHttpSession adminSession = login(createAdmin().getEmail());

        // Cannot delete a category that still has products.
        Long smartphonesId = categoryRepo.findByNameIgnoreCase("Smartphones").orElseThrow().getId();
        mockMvc.perform(delete("/api/admin/categories/{id}", smartphonesId)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isConflict());

        // Create a temporary product, place an order, verify active delete blocked, deliver it, then delete product.
        String productJson = """
                {
                  "name":"Historical Snapshot Device",
                  "model":"SSPH-HIST-01",
                  "brand":"TestBrand",
                  "description":"Temporary product for historical order snapshot test.",
                  "category":"Smartphones",
                  "price":4999.00,
                  "releaseDate":"2025-02-01",
                  "stockQuantity":5,
                  "productAvailable":true,
                  "specifications":{"size":"Compact","color":"Black","features":["Durable"]}
                }
                """;
        MvcResult created = mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(productJson))
                        .file(pngPart())
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andReturn();
        int productId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asInt();

        MockHttpSession customerSession = registerAndLogin(uniqueEmail());
        long addressId = createAddress(customerSession, true);
        MvcResult orderResult = mockMvc.perform(post("/api/checkout")
                        .session(customerSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":%d,"items":[{"productId":%d,"quantity":1}]}
                                """.formatted(addressId, productId)))
                .andExpect(status().isCreated())
                .andReturn();
        long orderId = objectMapper.readTree(orderResult.getResponse().getContentAsString()).get("id").asLong();

        Integer linkedProductRef = jdbcTemplate.queryForObject(
                "SELECT product_ref_id FROM order_lines WHERE order_id = ?", Integer.class, orderId
        );
        assertEquals(productId, linkedProductRef);

        // Cannot delete while order is active.
        mockMvc.perform(delete("/api/product/{id}", productId)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isConflict());

        // Move order through to DELIVERED.
        for (OrderStatus next : List.of(OrderStatus.CONFIRMED, OrderStatus.PROCESSING, OrderStatus.SHIPPED, OrderStatus.DELIVERED)) {
            mockMvc.perform(put("/api/admin/orders/{id}/status", orderId)
                            .session(adminSession)
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"status\":\"" + next.name() + "\"}"))
                    .andExpect(status().isOk());
        }

        // Now deleting product succeeds and preserves historical order line snapshot!
        mockMvc.perform(delete("/api/product/{id}", productId)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isNoContent());

        assertFalse(productRepo.existsById(productId));
        mockMvc.perform(get("/api/orders/{id}", orderId).session(customerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].productName").value("Historical Snapshot Device"))
                .andExpect(jsonPath("$.items[0].productId").value(productId));
    }

    @Test
    void defaultAddressInvariantsHoldAcrossCrudAndConcurrentRequests() throws Exception {
        String email = uniqueEmail();
        MockHttpSession session = registerAndLogin(email);
        CustomerAccount account = accountRepo.findByEmailIgnoreCase(email).orElseThrow();

        // First address becomes default automatically even if false is sent.
        long firstId = createAddress(session, false);
        assertTrue(addressRepo.findById(firstId).orElseThrow().isDefaultAddress());

        // Second address with default=true unsets the first.
        long secondId = createAddress(session, true);
        assertFalse(addressRepo.findById(firstId).orElseThrow().isDefaultAddress());
        assertTrue(addressRepo.findById(secondId).orElseThrow().isDefaultAddress());

        // Deleting the default promotes the remaining address.
        mockMvc.perform(delete("/api/addresses/{id}", secondId).session(session).with(csrf()))
                .andExpect(status().isNoContent());
        assertTrue(addressRepo.findById(firstId).orElseThrow().isDefaultAddress());

        // Concurrent default-address creations must leave exactly ONE default address.
        CountDownLatch ready = new CountDownLatch(4);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < 4; i++) {
                final int idx = i;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    mockMvc.perform(post("/api/addresses")
                                    .session(session)
                                    .with(csrf())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(addressJson("Concurrent " + idx, true)))
                            .andExpect(status().isCreated());
                    return null;
                }));
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            for (Future<?> f : futures) {
                f.get(10, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        long defaultCount = addressRepo.findByAccount_IdOrderByDefaultAddressDescIdAsc(account.getId()).stream()
                .filter(CustomerAddress::isDefaultAddress)
                .count();
        assertEquals(1, defaultCount);
    }

    @Test
    void cancellationPreservesHiddenProductVisibilityAndRestoresActiveSoldOutProduct() throws Exception {
        MockHttpSession adminSession = login(createAdmin().getEmail());
        MockHttpSession customerSession = registerAndLogin(uniqueEmail());
        long addressId = createAddress(customerSession, true);

        // Create product with stock=2 and buy all 2 units (sold out, active=true).
        Product activeProduct = createTempProduct(2, true);
        long soldOutOrderId = checkout(customerSession, addressId, activeProduct.getId(), 2);
        Product afterSoldOut = productRepo.findById(activeProduct.getId()).orElseThrow();
        assertEquals(0, afterSoldOut.getStockQuantity());
        assertFalse(afterSoldOut.isProductAvailable());
        assertTrue(afterSoldOut.isActive());

        // Cancelling restores stock AND re-enables productAvailable because it is active.
        cancelOrder(adminSession, soldOutOrderId);
        Product afterActiveCancel = productRepo.findById(activeProduct.getId()).orElseThrow();
        assertEquals(2, afterActiveCancel.getStockQuantity());
        assertTrue(afterActiveCancel.isProductAvailable());

        // Now create another product, buy 1, then admin hides/discontinues it via inventory API.
        Product hiddenProduct = createTempProduct(5, true);
        long hiddenOrderId = checkout(customerSession, addressId, hiddenProduct.getId(), 1);
        mockMvc.perform(put("/api/admin/inventory/{productId}", hiddenProduct.getId())
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stockQuantity\":4,\"productAvailable\":false}"))
                .andExpect(status().isOk());

        // Cancelling restores stock (4 -> 5), while KEEPING the hidden product unavailable!
        cancelOrder(adminSession, hiddenOrderId);
        Product afterHiddenCancel = productRepo.findById(hiddenProduct.getId()).orElseThrow();
        assertEquals(5, afterHiddenCancel.getStockQuantity());
        assertFalse(afterHiddenCancel.isProductAvailable());
        assertFalse(afterHiddenCancel.isActive());

        // Multiple order lines for the same product restore combined quantity atomically.
        CustomerAccount account = accountRepo.findAll().stream()
                .filter(a -> a.getRole() == AccountRole.CUSTOMER)
                .findFirst()
                .orElseThrow();
        CustomerAddress address = addressRepo.findById(addressId).orElseThrow();
        CustomerOrder multiLine = new CustomerOrder();
        multiLine.setAccount(account);
        multiLine.setStatus(OrderStatus.PENDING);
        multiLine.setTotal(BigDecimal.valueOf(300));
        multiLine.setRecipientName(address.getRecipientName());
        multiLine.setDeliveryPhone(address.getPhone());
        multiLine.setDeliveryLine1(address.getLine1());
        multiLine.setDeliveryCity(address.getCity());
        multiLine.setDeliveryRegion(address.getRegion());
        multiLine.setDeliveryPostalCode(address.getPostalCode());
        multiLine.setDeliveryCountry(address.getCountry());
        for (int qty : List.of(1, 2)) {
            OrderLine line = new OrderLine();
            line.setOrder(multiLine);
            line.setProductId(activeProduct.getId());
            line.setProduct(afterActiveCancel);
            line.setProductName(afterActiveCancel.getName());
            line.setQuantity(qty);
            line.setUnitPrice(BigDecimal.valueOf(100));
            multiLine.getItems().add(line);
        }
        CustomerOrder savedMulti = orderRepo.saveAndFlush(multiLine);
        int stockBefore = productRepo.findById(activeProduct.getId()).orElseThrow().getStockQuantity();
        orderService.updateStatus(savedMulti.getId(), OrderStatus.CANCELLED);
        assertEquals(stockBefore + 3, productRepo.findById(activeProduct.getId()).orElseThrow().getStockQuantity());
    }

    @Test
    void imageUploadSupportsImageJpgAndRejectsSpoofedOrUnsupportedFiles() throws Exception {
        MockHttpSession adminSession = login(createAdmin().getEmail());
        String productJson = """
                {
                  "name":"JPEG Alias Product",
                  "model":"SSPH-JPG-01",
                  "brand":"TestBrand",
                  "description":"Tests image/jpg alias and nosniff headers.",
                  "category":"Smartphones",
                  "price":1999.00,
                  "releaseDate":"2025-03-01",
                  "stockQuantity":5,
                  "productAvailable":true,
                  "specifications":{"size":"Standard","color":"White","features":["Camera"]}
                }
                """;

        // Genuine JPEG declared as image/jpg must succeed and normalize to image/jpeg.
        MockMultipartFile jpgFile = new MockMultipartFile("imageFile", "photo.jpg", "image/jpg", TINY_JPEG);
        MvcResult created = mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(productJson))
                        .file(jpgFile)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageType").value("image/jpeg"))
                .andReturn();
        int productId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asInt();

        mockMvc.perform(get("/api/product/{id}/image", productId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Type", "image/jpeg"));

        // Spoofed PNG header with non-image bytes must be rejected.
        MockMultipartFile spoofed = new MockMultipartFile(
                "imageFile", "fake.png", MediaType.IMAGE_PNG_VALUE, "not-a-real-png".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(productJson))
                        .file(spoofed)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isBadRequest());

        // Unsupported SVG format must be rejected.
        MockMultipartFile svg = new MockMultipartFile(
                "imageFile", "icon.svg", "image/svg+xml", "<svg></svg>".getBytes(StandardCharsets.UTF_8)
        );
        mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(productJson))
                        .file(svg)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isBadRequest());

        // Oversized (> 5 MB) file must be rejected.
        byte[] oversized = new byte[5 * 1024 * 1024 + 10];
        System.arraycopy(TINY_PNG, 0, oversized, 0, TINY_PNG.length);
        MockMultipartFile huge = new MockMultipartFile("imageFile", "huge.png", MediaType.IMAGE_PNG_VALUE, oversized);
        mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(productJson))
                        .file(huge)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().is4xxClientError());

        // Corrupted imageType in DB returns 404 safely instead of 500.
        ProductImage corrupted = productImageRepo.findById(productId).orElseThrow();
        corrupted.setImageType("not a valid mime type");
        productImageRepo.saveAndFlush(corrupted);
        mockMvc.perform(get("/api/product/{id}/image", productId))
                .andExpect(status().isNotFound());
    }

    @Test
    void searchHandlesBlankWhitespaceWildcardsAndSpecialCharactersSafely() throws Exception {
        mockMvc.perform(get("/api/products/search").param("keyword", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0))
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/products/search").param("keyword", "    "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/products/search").param("keyword", "%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/products/search").param("keyword", "_"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/products/search").param("keyword", "O'Brien\\test"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/products/search").param("keyword", "a".repeat(101)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/products/search").param("keyword", "SSPH-PHN-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].model").value("SSPH-PHN-001"));
    }

    @Test
    void passwordChangeRevokesOtherSessionsKeepsCurrentSessionAndBlocksReuse() throws Exception {
        String email = uniqueEmail();
        String newPassword = "BrandNewPassphrase456!";
        MockHttpSession sessionA = registerAndLogin(email);
        MockHttpSession sessionB = login(email);
        String originalSessionAId = sessionA.getId();

        // Wrong current password rejected.
        mockMvc.perform(put("/api/me/password")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"WrongOldPass123!\",\"newPassword\":\"" + newPassword + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Current password is incorrect."));

        // Reusing current password rejected.
        mockMvc.perform(put("/api/me/password")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("New password must be different from your current password."));

        // Valid change returns 204, rotates current session, and revokes session B.
        mockMvc.perform(put("/api/me/password")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"" + newPassword + "\"}"))
                .andExpect(status().isNoContent());

        assertNotEquals(originalSessionAId, sessionA.getId());

        // Caller's rotated session remains valid.
        mockMvc.perform(get("/api/me").session(sessionA))
                .andExpect(status().isOk());

        // Other session is immediately rejected with 401.
        mockMvc.perform(get("/api/me").session(sessionB))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Session expired. Please sign in again."));

        // Old password no longer authenticates; new password does.
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("198.51.100.77"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("198.51.100.78"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + newPassword + "\"}"))
                .andExpect(status().isOk());
    }

    private Product createTempProduct(int stock, boolean available) {
        Product p = new Product();
        p.setName("Temp P2 Item " + UUID.randomUUID().toString().substring(0, 8));
        p.setModel("SSPH-TMP");
        p.setBrand("TestBrand");
        p.setDescription("Temporary item for P2 cancellation visibility test.");
        p.setPrice(BigDecimal.valueOf(500));
        p.setCategory("Smartphones");
        p.setCategoryEntity(categoryRepo.findByNameIgnoreCase("Smartphones").orElseThrow());
        p.setReleaseDate(LocalDate.of(2025, 1, 15));
        p.setStockQuantity(stock);
        p.setActive(available);
        p.setProductAvailable(available && stock > 0);
        p.setSpecifications(Map.of("size", "Std", "color", "Black", "features", List.of("Feature")));
        return productRepo.saveAndFlush(p);
    }

    private long checkout(MockHttpSession session, long addressId, int productId, int qty) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/checkout")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":%d,"items":[{"productId":%d,"quantity":%d}]}
                                """.formatted(addressId, productId, qty)))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private void cancelOrder(MockHttpSession adminSession, long orderId) throws Exception {
        mockMvc.perform(put("/api/admin/orders/{id}/status", orderId)
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CANCELLED\"}"))
                .andExpect(status().isOk());
    }

    private long createAddress(MockHttpSession session, boolean defaultAddress) throws Exception {
        String response = mockMvc.perform(post("/api/addresses")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressJson("Home", defaultAddress)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode node = objectMapper.readTree(response);
        assertNotNull(node.get("id"));
        return node.get("id").asLong();
    }

    private static String addressJson(String label, boolean defaultAddress) {
        return """
                {
                  "label":"%s",
                  "recipientName":"P2 Tester",
                  "phone":"5550101",
                  "line1":"1 Example Street",
                  "line2":"",
                  "city":"Pune",
                  "region":"Maharashtra",
                  "postalCode":"411001",
                  "country":"India",
                  "defaultAddress":%s
                }
                """.formatted(label, defaultAddress);
    }

    private static MockMultipartFile jsonPart(String json) {
        return new MockMultipartFile("product", "", MediaType.APPLICATION_JSON_VALUE, json.getBytes(StandardCharsets.UTF_8));
    }

    private static MockMultipartFile pngPart() {
        return new MockMultipartFile("imageFile", "tiny.png", MediaType.IMAGE_PNG_VALUE, TINY_PNG);
    }

    private MockHttpSession registerAndLogin(String email) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"P2 Customer","email":"%s","password":"%s"}
                                """.formatted(email, PASSWORD)))
                .andExpect(status().isCreated());
        return login(email);
    }

    private MockHttpSession login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private CustomerAccount createAdmin() {
        CustomerAccount admin = new CustomerAccount();
        admin.setFullName("P2 Admin");
        admin.setEmail(uniqueEmail());
        admin.setPasswordHash(passwordEncoder.encode(PASSWORD));
        admin.setRole(AccountRole.ADMIN);
        admin.setEnabled(true);
        return accountRepo.save(admin);
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }
}
