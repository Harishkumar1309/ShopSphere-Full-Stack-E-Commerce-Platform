package com.cart.ecom_proj;

import com.cart.ecom_proj.model.AccountRole;
import com.cart.ecom_proj.model.CustomerAccount;
import com.cart.ecom_proj.model.CustomerOrder;
import com.cart.ecom_proj.model.OrderLine;
import com.cart.ecom_proj.model.OrderStatus;
import com.cart.ecom_proj.model.Product;
import com.cart.ecom_proj.model.ProductImage;
import com.cart.ecom_proj.repo.CustomerAccountRepo;
import com.cart.ecom_proj.repo.CustomerOrderRepo;
import com.cart.ecom_proj.repo.ProductImageRepo;
import com.cart.ecom_proj.repo.ProductRepo;
import com.cart.ecom_proj.security.AuthRateLimiter;
import com.cart.ecom_proj.validation.BcryptPasswordValidator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
class P3PerformanceSecurityAndPaginationTests {
    private static final String PASSWORD = "SecurePassphrase123!";
    private static final byte[] TINY_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
    );
    private static final byte[] TINY_PNG_2 = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private CustomerAccountRepo accountRepo;

    @Autowired
    private CustomerOrderRepo orderRepo;

    @Autowired
    private ProductRepo productRepo;

    @Autowired
    private ProductImageRepo productImageRepo;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthRateLimiter authRateLimiter;

    @Autowired
    private CorsConfigurationSource corsConfigurationSource;

    @BeforeEach
    void setUp() {
        authRateLimiter.clear();
    }

    @Test
    void customerSummariesAvoidNPlusOneAndIncludeZeroOrderCustomers() throws Exception {
        CustomerAccount admin = createAccount(AccountRole.ADMIN);
        MockHttpSession adminSession = login(admin.getEmail());

        CustomerAccount cZero = createAccount(AccountRole.CUSTOMER);
        CustomerAccount cTwo = createAccount(AccountRole.CUSTOMER);
        CustomerAccount cThree = createAccount(AccountRole.CUSTOMER);
        createOrders(cTwo, 2);
        createOrders(cThree, 3);

        Statistics stats = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        String body = mockMvc.perform(get("/api/admin/customers")
                        .param("page", "0")
                        .param("size", "50")
                        .session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andReturn()
                .getResponse()
                .getContentAsString();

        // Grouped LEFT JOIN query + count query (plus session check lookup in EnabledAccountFilter) — constant regardless of N.
        long preparedStatements = stats.getPrepareStatementCount();
        assertTrue(preparedStatements <= 4, "Expected constant query count, got: " + preparedStatements);

        JsonNode content = objectMapper.readTree(body).get("content");
        assertEquals(0L, findOrderCount(content, cZero.getId()));
        assertEquals(2L, findOrderCount(content, cTwo.getId()));
        assertEquals(3L, findOrderCount(content, cThree.getId()));
    }

    @Test
    void dashboardReturnsOnlyLatestEightOrdersNewestFirst() throws Exception {
        CustomerAccount admin = createAccount(AccountRole.ADMIN);
        MockHttpSession adminSession = login(admin.getEmail());
        CustomerAccount customer = createAccount(AccountRole.CUSTOMER);

        List<Long> createdIds = createOrders(customer, 12);
        long newestId = createdIds.get(createdIds.size() - 1);

        String body = mockMvc.perform(get("/api/admin/dashboard").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recentOrders.length()").value(8))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode recent = objectMapper.readTree(body).get("recentOrders");
        assertEquals(newestId, recent.get(0).get("id").asLong());
        assertEquals(customer.getFullName(), recent.get(0).get("customerName").asText());
        assertEquals(customer.getEmail(), recent.get(0).get("customerEmail").asText());
        assertTrue(recent.get(0).get("items").size() >= 1);
    }

    @Test
    void paginationSortingAndValidationWorkAcrossEndpoints() throws Exception {
        // First, middle, last pages of products.
        MvcResult page0 = mockMvc.perform(get("/api/products").param("page", "0").param("size", "10").param("sort", "price,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false))
                .andExpect(jsonPath("$.content.length()").value(10))
                .andReturn();
        JsonNode p0Node = objectMapper.readTree(page0.getResponse().getContentAsString());
        assertTrue(p0Node.get("totalElements").asLong() > 100);
        BigDecimal firstPrice = p0Node.get("content").get(0).get("price").decimalValue();
        BigDecimal secondPrice = p0Node.get("content").get(1).get("price").decimalValue();
        assertTrue(firstPrice.compareTo(secondPrice) >= 0);

        int lastPageIndex = p0Node.get("totalPages").asInt() - 1;
        mockMvc.perform(get("/api/products").param("page", String.valueOf(lastPageIndex)).param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.last").value(true));

        // Category filter + pagination.
        mockMvc.perform(get("/api/products").param("category", "Smartphones").param("page", "0").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5))
                .andExpect(jsonPath("$.content[0].category").value("Smartphones"));

        // Invalid page / size / sort rejected with 400.
        mockMvc.perform(get("/api/products").param("page", "-1").param("size", "10"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products").param("page", "0").param("size", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products").param("page", "0").param("size", "101"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/products").param("page", "0").param("size", "10").param("sort", "password,asc"))
                .andExpect(status().isBadRequest());

        // Customer vs admin order pagination authorization.
        CustomerAccount c1 = createAccount(AccountRole.CUSTOMER);
        CustomerAccount c2 = createAccount(AccountRole.CUSTOMER);
        createOrders(c1, 3);
        createOrders(c2, 2);
        MockHttpSession s1 = login(c1.getEmail());

        mockMvc.perform(get("/api/orders").param("page", "0").param("size", "2").session(s1))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get("/api/admin/orders").param("page", "0").param("size", "2").session(s1))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/orders").param("page", "0").param("size", "2"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void databaseIndexesExistForAuditedColumns() {
        List<String> indexNames = jdbcTemplate.queryForList(
                        "SELECT LOWER(INDEX_NAME) FROM INFORMATION_SCHEMA.INDEXES WHERE TABLE_SCHEMA = 'PUBLIC'",
                        String.class
                ).stream()
                .map(name -> name.toLowerCase(Locale.ROOT))
                .toList();

        Set<String> expected = Set.of(
                "idx_product_category_id",
                "idx_product_name",
                "idx_product_brand",
                "idx_product_stock_quantity",
                "idx_customer_orders_account_created",
                "idx_customer_addresses_account",
                "idx_order_lines_order"
        );
        for (String name : expected) {
            assertTrue(
                    indexNames.stream().anyMatch(actual -> actual.startsWith(name)),
                    "Missing index " + name + " in " + indexNames
            );
        }
    }

    @Test
    void productImagesAreStoredSeparatelyServedWithCachingAndSafeToString() throws Exception {
        MockHttpSession adminSession = login(createAccount(AccountRole.ADMIN).getEmail());
        String productJson = """
                {
                  "name":"Image Separation Product",
                  "model":"SSPH-IMG-01",
                  "brand":"TestBrand",
                  "description":"Verifies separate product_images table and ETag caching.",
                  "category":"Smartphones",
                  "price":2999.00,
                  "releaseDate":"2025-04-01",
                  "stockQuantity":5,
                  "productAvailable":true,
                  "specifications":{"size":"Standard","color":"Blue","features":["Crisp"]}
                }
                """;
        MockMultipartFile firstImage = new MockMultipartFile("imageFile", "one.png", MediaType.IMAGE_PNG_VALUE, TINY_PNG);
        MvcResult created = mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(productJson))
                        .file(firstImage)
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageName").value("one.png"))
                .andExpect(jsonPath("$.imageData").doesNotExist())
                .andExpect(jsonPath("$.imageDate").doesNotExist())
                .andReturn();
        int productId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asInt();

        // Confirm stored in product_images table and safe toString().
        ProductImage storedImage = productImageRepo.findById(productId).orElseThrow();
        assertArrayEquals(TINY_PNG, storedImage.getImageData());
        assertFalse(storedImage.toString().contains("iVBOR"));

        Product product = productRepo.findById(productId).orElseThrow();
        assertFalse(product.toString().contains("iVBOR"));

        // Image endpoint returns bytes, nosniff, Cache-Control, and ETag.
        MvcResult imageResult = mockMvc.perform(get("/api/product/{id}/image", productId))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, MediaType.IMAGE_PNG_VALUE))
                .andExpect(header().exists(HttpHeaders.CACHE_CONTROL))
                .andExpect(header().exists(HttpHeaders.ETAG))
                .andReturn();
        assertArrayEquals(TINY_PNG, imageResult.getResponse().getContentAsByteArray());
        String firstEtag = imageResult.getResponse().getHeader(HttpHeaders.ETAG);

        // Conditional GET with matching ETag returns 304 Not Modified.
        mockMvc.perform(get("/api/product/{id}/image", productId)
                        .header(HttpHeaders.IF_NONE_MATCH, firstEtag))
                .andExpect(status().isNotModified())
                .andExpect(header().string(HttpHeaders.ETAG, firstEtag));

        // Replacing image updates ETag and served bytes.
        MockMultipartFile secondImage = new MockMultipartFile("imageFile", "two.png", MediaType.IMAGE_PNG_VALUE, TINY_PNG_2);
        mockMvc.perform(multipart("/api/product/{id}", productId)
                        .file(jsonPart(productJson))
                        .file(secondImage)
                        .with(req -> { req.setMethod("PUT"); return req; })
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imageName").value("two.png"));

        MvcResult updatedImageResult = mockMvc.perform(get("/api/product/{id}/image", productId))
                .andExpect(status().isOk())
                .andReturn();
        assertArrayEquals(TINY_PNG_2, updatedImageResult.getResponse().getContentAsByteArray());
        assertNotEquals(firstEtag, updatedImageResult.getResponse().getHeader(HttpHeaders.ETAG));
    }

    @Test
    void corsDoesNotExposeSetCookieHeader() {
        CorsConfiguration cors = corsConfigurationSource.getCorsConfiguration(
                new org.springframework.mock.web.MockHttpServletRequest("GET", "/api/products")
        );
        assertNotNull(cors);
        assertTrue(cors.getExposedHeaders() == null || !cors.getExposedHeaders().contains("Set-Cookie"));
    }

    @Test
    void bcryptPasswordValidatorEnforcesUtf8ByteLimitConsistently() throws Exception {
        // ASCII valid.
        assertTrue(BcryptPasswordValidator.isValidPassword("ValidAsciiPass12!"));
        // Multi-byte valid: 12 x 3-byte chars = 36 bytes (<= 72 bytes, >= 12 chars).
        String validUnicode = "स".repeat(12);
        assertTrue(BcryptPasswordValidator.isValidPassword(validUnicode));
        // Multi-byte invalid: 25 x 3-byte chars = 75 UTF-8 bytes (> 72 bytes despite only 25 chars).
        String tooManyBytesUnicode = "स".repeat(25);
        assertFalse(BcryptPasswordValidator.isValidPassword(tooManyBytesUnicode));
        // Too short.
        assertFalse(BcryptPasswordValidator.isValidPassword("Short1!"));

        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("203.0.113.88"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Unicode Test","email":"%s","password":"%s"}
                                """.formatted(uniqueEmail(), tooManyBytesUnicode)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.password").exists());

        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("203.0.113.89"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Unicode Valid","email":"%s","password":"%s"}
                                """.formatted(uniqueEmail(), validUnicode)))
                .andExpect(status().isCreated());
    }

    private List<Long> createOrders(CustomerAccount customer, int count) {
        Product product = productRepo.findAll().get(0);
        List<Long> ids = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            CustomerOrder order = new CustomerOrder();
            order.setAccount(customer);
            order.setStatus(OrderStatus.PENDING);
            order.setTotal(product.getPrice());
            order.setRecipientName(customer.getFullName());
            order.setDeliveryPhone("5550101");
            order.setDeliveryLine1("10 Test Road");
            order.setDeliveryCity("Pune");
            order.setDeliveryRegion("Maharashtra");
            order.setDeliveryPostalCode("411001");
            order.setDeliveryCountry("India");
            OrderLine line = new OrderLine();
            line.setOrder(order);
            line.setProductId(product.getId());
            line.setProduct(product);
            line.setProductName(product.getName());
            line.setQuantity(1);
            line.setUnitPrice(product.getPrice());
            order.getItems().add(line);
            ids.add(orderRepo.saveAndFlush(order).getId());
        }
        return ids;
    }

    private static long findOrderCount(JsonNode content, Long customerId) {
        for (JsonNode node : content) {
            if (node.get("id").asLong() == customerId) {
                return node.get("orderCount").asLong();
            }
        }
        throw new AssertionError("Customer ID " + customerId + " not found in response.");
    }

    private CustomerAccount createAccount(AccountRole role) {
        CustomerAccount account = new CustomerAccount();
        account.setFullName(role.name() + " User");
        account.setEmail(uniqueEmail());
        account.setPasswordHash(passwordEncoder.encode(PASSWORD));
        account.setRole(role);
        account.setEnabled(true);
        return accountRepo.saveAndFlush(account);
    }

    private MockHttpSession login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("198.51.100." + ((email.hashCode() & 0x7f) + 1)); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private static MockMultipartFile jsonPart(String json) {
        return new MockMultipartFile("product", "", MediaType.APPLICATION_JSON_VALUE, json.getBytes(StandardCharsets.UTF_8));
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }
}
