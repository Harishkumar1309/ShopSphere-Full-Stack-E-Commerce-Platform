package com.cart.ecom_proj;

import com.cart.ecom_proj.model.AccountRole;
import com.cart.ecom_proj.model.CustomerAccount;
import com.cart.ecom_proj.repo.CustomerAccountRepo;
import com.cart.ecom_proj.security.AuthRateLimiter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.TimeZone;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class P1ValidationAndDtoTests {
    private static final String PASSWORD = "SecurePassphrase123!";
    // Minimal valid 1x1 PNG bytes.
    private static final byte[] TINY_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
    );

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CustomerAccountRepo accountRepo;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AuthRateLimiter authRateLimiter;

    @BeforeEach
    void setUp() {
        authRateLimiter.clear();
    }

    @Test
    void productSupports1000CharDescription120CharNameAndCheckoutSnapshot() throws Exception {
        MockHttpSession adminSession = login(createAdmin().getEmail());
        String maxName = "N".repeat(120);
        String maxDescription = "D".repeat(1000);

        String productJson = """
                {
                  "name":"%s",
                  "model":"SSPH-P1-120",
                  "brand":"TestBrand",
                  "description":"%s",
                  "category":"Smartphones",
                  "price":19999.50,
                  "releaseDate":"2025-01-01",
                  "stockQuantity":5,
                  "productAvailable":true,
                  "specifications":{"size":"6.1-inch","color":"Black","features":["5G"]}
                }
                """.formatted(maxName, maxDescription);

        MvcResult createdResult = mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(productJson))
                        .file(pngPart())
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(maxName))
                .andExpect(jsonPath("$.description").value(maxDescription))
                .andExpect(jsonPath("$.releaseDate").value("2025-01-01"))
                .andExpect(jsonPath("$.imageDate").doesNotExist())
                .andReturn();

        int productId = objectMapper.readTree(createdResult.getResponse().getContentAsString()).get("id").asInt();

        // Checkout snapshot must safely store the full 120-character product name.
        MockHttpSession customerSession = registerAndLogin(uniqueEmail());
        long addressId = createAddress(customerSession);
        mockMvc.perform(post("/api/checkout")
                        .session(customerSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":%d,"items":[{"productId":%d,"quantity":1}]}
                                """.formatted(addressId, productId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].productName").value(maxName));
    }

    @Test
    void productDtoRejectsInvalidAndOverLengthFields() throws Exception {
        MockHttpSession adminSession = login(createAdmin().getEmail());

        String overLengthJson = """
                {
                  "name":"%s",
                  "model":"SSPH-BAD-01",
                  "brand":"TestBrand",
                  "description":"%s",
                  "category":"Smartphones",
                  "price":-10,
                  "releaseDate":"2025-01-01",
                  "stockQuantity":1,
                  "productAvailable":true,
                  "specifications":{"size":"6.1-inch","color":"Black","features":["5G"]}
                }
                """.formatted("N".repeat(121), "D".repeat(1001));

        mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(overLengthJson))
                        .file(pngPart())
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists())
                .andExpect(jsonPath("$.fieldErrors.description").exists())
                .andExpect(jsonPath("$.fieldErrors.price").exists());

        // Missing color in specifications must be rejected.
        String badSpecJson = """
                {
                  "name":"Valid Name",
                  "model":"SSPH-BAD-02",
                  "brand":"TestBrand",
                  "description":"Valid description",
                  "category":"Smartphones",
                  "price":1000.00,
                  "releaseDate":"2025-01-01",
                  "stockQuantity":3,
                  "productAvailable":true,
                  "specifications":{"size":"6.1-inch","features":["5G"]}
                }
                """;

        mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(badSpecJson))
                        .file(pngPart())
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Specifications must include a color."));

        // Missing stockQuantity on create must be rejected.
        String missingStockJson = """
                {
                  "name":"Valid Name",
                  "model":"SSPH-BAD-03",
                  "brand":"TestBrand",
                  "description":"Valid description",
                  "category":"Smartphones",
                  "price":1000.00,
                  "releaseDate":"2025-01-01",
                  "specifications":{"size":"6.1-inch","color":"Black","features":["5G"]}
                }
                """;

        mockMvc.perform(multipart("/api/product")
                        .file(jsonPart(missingStockJson))
                        .file(pngPart())
                        .session(adminSession)
                        .with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Stock quantity must be 0 or greater."));
    }

    @Test
    void localDateSerializesWithoutOneDayShiftOnReadAndUpdate() throws Exception {
        TimeZone originalZone = TimeZone.getDefault();
        try {
            // IST (+05:30) previously shifted 2025-01-01 to 2024-12-31T18:30:00.000+00:00.
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"));

            String body = mockMvc.perform(get("/api/product/1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.releaseDate").value("2025-01-01"))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();

            JsonNode initial = objectMapper.readTree(body);
            assertEquals("2025-01-01", initial.get("releaseDate").asText());

            MockHttpSession adminSession = login(createAdmin().getEmail());
            String updateJson = """
                    {
                      "name":"%s",
                      "model":"%s",
                      "brand":"%s",
                      "description":"%s",
                      "category":"%s",
                      "price":%s,
                      "releaseDate":"2025-01-01",
                      "specifications":{"size":"6.1-inch OLED display","color":"Graphite","features":["5G connectivity"]}
                    }
                    """.formatted(
                    initial.get("name").asText(),
                    initial.get("model").asText(),
                    initial.get("brand").asText(),
                    initial.get("description").asText(),
                    initial.get("category").asText(),
                    initial.get("price").asText()
            );

            mockMvc.perform(multipart("/api/product/1")
                            .file(jsonPart(updateJson))
                            .with(req -> {
                                req.setMethod("PUT");
                                return req;
                            })
                            .session(adminSession)
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.releaseDate").value("2025-01-01"));

            mockMvc.perform(get("/api/product/1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.releaseDate").value("2025-01-01"));
        } finally {
            TimeZone.setDefault(originalZone);
        }
    }

    @Test
    void checkoutValidatesNestedItemConstraints() throws Exception {
        MockHttpSession customerSession = registerAndLogin(uniqueEmail());
        long addressId = createAddress(customerSession);

        mockMvc.perform(post("/api/checkout")
                        .session(customerSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"addressId":%d,"items":[{"productId":0,"quantity":0}]}
                                """.formatted(addressId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors").exists());
    }

    @Test
    void enabledRequestRequiresExplicitBooleanAndTogglesAccount() throws Exception {
        MockHttpSession adminSession = login(createAdmin().getEmail());
        CustomerAccount customer = createCustomer();

        // Omitted field must fail with 400 (must NOT default to false).
        mockMvc.perform(put("/api/admin/customers/{id}/enabled", customer.getId())
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.enabled").exists());
        assertTrue(accountRepo.findById(customer.getId()).orElseThrow().isEnabled());

        // Explicit null must fail with 400.
        mockMvc.perform(put("/api/admin/customers/{id}/enabled", customer.getId())
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":null}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.enabled").exists());
        assertTrue(accountRepo.findById(customer.getId()).orElseThrow().isEnabled());

        // Explicit false disables.
        mockMvc.perform(put("/api/admin/customers/{id}/enabled", customer.getId())
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        assertFalse(accountRepo.findById(customer.getId()).orElseThrow().isEnabled());

        // Explicit true re-enables.
        mockMvc.perform(put("/api/admin/customers/{id}/enabled", customer.getId())
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true));
        assertTrue(accountRepo.findById(customer.getId()).orElseThrow().isEnabled());
    }

    private static MockMultipartFile jsonPart(String json) {
        return new MockMultipartFile("product", "", MediaType.APPLICATION_JSON_VALUE, json.getBytes(StandardCharsets.UTF_8));
    }

    private static MockMultipartFile pngPart() {
        return new MockMultipartFile("imageFile", "tiny.png", MediaType.IMAGE_PNG_VALUE, TINY_PNG);
    }

    private long createAddress(MockHttpSession session) throws Exception {
        String response = mockMvc.perform(post("/api/addresses")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "label":"Home",
                                  "recipientName":"P1 Tester",
                                  "phone":"5550101",
                                  "line1":"1 Example Street",
                                  "line2":"",
                                  "city":"Pune",
                                  "region":"Maharashtra",
                                  "postalCode":"411001",
                                  "country":"India",
                                  "defaultAddress":true
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private MockHttpSession registerAndLogin(String email) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"P1 Customer","email":"%s","password":"%s"}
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
        admin.setFullName("P1 Admin");
        admin.setEmail(uniqueEmail());
        admin.setPasswordHash(passwordEncoder.encode(PASSWORD));
        admin.setRole(AccountRole.ADMIN);
        admin.setEnabled(true);
        return accountRepo.save(admin);
    }

    private CustomerAccount createCustomer() {
        CustomerAccount customer = new CustomerAccount();
        customer.setFullName("P1 Customer");
        customer.setEmail(uniqueEmail());
        customer.setPasswordHash(passwordEncoder.encode(PASSWORD));
        customer.setRole(AccountRole.CUSTOMER);
        customer.setEnabled(true);
        return accountRepo.save(customer);
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }
}
