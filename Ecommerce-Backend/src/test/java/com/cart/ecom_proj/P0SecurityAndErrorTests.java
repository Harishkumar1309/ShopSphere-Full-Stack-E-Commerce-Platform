package com.cart.ecom_proj;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.cart.ecom_proj.exception.GlobalExceptionHandler;
import com.cart.ecom_proj.security.AuthRateLimiter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class P0SecurityAndErrorTests {
    private static final String VALID_PASSWORD = "ValidLongPassphrase123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthRateLimiter authRateLimiter;

    private ListAppender<ILoggingEvent> logAppender;
    private Logger rootLogger;

    @BeforeEach
    void setUp() {
        authRateLimiter.clear();
        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        logAppender = new ListAppender<>();
        logAppender.start();
        rootLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        rootLogger.detachAppender(logAppender);
        logAppender.stop();
        authRateLimiter.clear();
    }

    @Test
    void registrationValidationFailureNeverLogsPasswordAndReturnsProblemDetail() throws Exception {
        String shortSecret = "ShortPw!9";
        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("192.0.2.1"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Log Test","email":"%s","password":"%s"}
                                """.formatted(uniqueEmail(), shortSecret)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.type").value("urn:shopsphere:error:validation-failed"))
                .andExpect(jsonPath("$.title").value("Validation failed"))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("One or more fields are invalid."))
                .andExpect(jsonPath("$.instance").value("/api/auth/register"))
                .andExpect(jsonPath("$.fieldErrors.password").exists());

        assertSecretNotLogged(shortSecret);
    }

    @Test
    void passwordUpdateValidationFailureNeverLogsPasswordAndReturnsProblemDetail() throws Exception {
        String email = uniqueEmail();
        MockHttpSession session = registerAndLogin(email, "192.0.2.2");
        String currentSecret = VALID_PASSWORD;
        String newShortSecret = "TinyPw!42";

        logAppender.list.clear();
        mockMvc.perform(put("/api/me/password")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"%s","newPassword":"%s"}
                                """.formatted(currentSecret, newShortSecret)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.newPassword").exists());

        assertSecretNotLogged(currentSecret);
        assertSecretNotLogged(newShortSecret);
    }

    @Test
    void unauthenticatedErrorsReturnAccurateStatusCodesAndJsonBodies() throws Exception {
        // 404 on unknown public product must NOT be masked as 401.
        mockMvc.perform(get("/api/product/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.detail").value("Product not found."))
                .andExpect(jsonPath("$.instance").value("/api/product/999999"));

        // 401 on wrong login credentials returns JSON ProblemDetail.
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("192.0.2.3"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"nobody@example.test","password":"WrongPassword123!"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Email or password is incorrect."));

        // 409 on duplicate registration returns JSON ProblemDetail.
        String email = uniqueEmail();
        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("192.0.2.4"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"First","email":"%s","password":"%s"}
                                """.formatted(email, VALID_PASSWORD)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("192.0.2.4"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Second","email":"%s","password":"%s"}
                                """.formatted(email, VALID_PASSWORD)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("An account with this email already exists."));

        // 400 on malformed JSON never echoes raw body secrets.
        String rawSecretSnippet = "MalformedBodySecret987!";
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("192.0.2.5"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\": \"" + rawSecretSnippet))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Request body is missing or malformed."));
        assertSecretNotLogged(rawSecretSnippet);

        // Protected endpoints stay protected (401 guest, 403 customer) with ProblemDetail JSON.
        mockMvc.perform(get("/api/admin/dashboard"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.detail").value("Authentication is required."));

        // Direct external request to /error stays protected (only DispatcherType.ERROR is permitted).
        mockMvc.perform(get("/error"))
                .andExpect(status().isUnauthorized());

        MockHttpSession customerSession = login(email, "192.0.2.4");
        mockMvc.perform(get("/api/admin/dashboard").session(customerSession))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.detail").value("Access is forbidden."));
    }

    @Test
    void unexpectedExceptionHandlerNeverLeaksInternalDetails() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/products");
        var response = handler.handleUnexpected(new RuntimeException("SELECT secret FROM users"), request);

        assertEquals(500, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertEquals("Internal Server Error", response.getBody().getTitle());
        assertEquals("An unexpected error occurred.", response.getBody().getDetail());
        assertFalse(response.getBody().getDetail().contains("SELECT"));
    }

    @Test
    void loginRateLimiterEnforces429WithoutAccountEnumeration() throws Exception {
        String existingEmail = uniqueEmail();
        register(existingEmail, "192.0.2.10");

        String missingEmail = uniqueEmail();
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .with(csrf())
                            .with(req -> { req.setRemoteAddr("192.0.2.11"); return req; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email":"%s","password":"WrongPassword123!"}
                                    """.formatted(existingEmail)))
                    .andExpect(status().isUnauthorized());
        }

        // 6th attempt on existing account returns 429 with Retry-After.
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("192.0.2.11"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"WrongPassword123!"}
                                """.formatted(existingEmail)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.detail").value("Too many login attempts. Please try again later."));

        // Same limit and identical 429 response for a non-existent email (no enumeration).
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .with(csrf())
                            .with(req -> { req.setRemoteAddr("192.0.2.12"); return req; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email":"%s","password":"WrongPassword123!"}
                                    """.formatted(missingEmail)))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("192.0.2.12"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"WrongPassword123!"}
                                """.formatted(missingEmail)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.detail").value("Too many login attempts. Please try again later."));

        // Legitimate login from a different IP still succeeds.
        login(existingEmail, "192.0.2.13");
    }

    @Test
    void registrationRateLimiterBlocksAbuseFromSameIp() throws Exception {
        for (int i = 0; i < 10; i++) {
            register(uniqueEmail(), "192.0.2.50");
        }
        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("192.0.2.50"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Abuse Test","email":"%s","password":"%s"}
                                """.formatted(uniqueEmail(), VALID_PASSWORD)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.status").value(429));
    }

    private void assertSecretNotLogged(String secret) {
        for (ILoggingEvent event : logAppender.list) {
            assertFalse(
                    event.getFormattedMessage().contains(secret),
                    "Sensitive secret leaked into log message: " + event.getLoggerName()
            );
        }
    }

    private void register(String email, String remoteAddr) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr(remoteAddr); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Test User","email":"%s","password":"%s"}
                                """.formatted(email, VALID_PASSWORD)))
                .andExpect(status().isCreated());
    }

    private MockHttpSession registerAndLogin(String email, String remoteAddr) throws Exception {
        register(email, remoteAddr);
        return login(email, remoteAddr);
    }

    private MockHttpSession login(String email, String remoteAddr) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr(remoteAddr); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s"}
                                """.formatted(email, VALID_PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    private static String uniqueEmail() {
        return UUID.randomUUID() + "@example.test";
    }
}
