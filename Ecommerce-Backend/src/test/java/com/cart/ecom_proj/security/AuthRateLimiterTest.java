package com.cart.ecom_proj.security;

import com.cart.ecom_proj.exception.RateLimitExceededException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthRateLimiterTest {

    @Test
    void enforcesPerAccountLimitAndRecoversAfterWindow() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-25T10:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(
                true, 20, 3, Duration.ofMinutes(5), 10, Duration.ofHours(1), 100, false, clock
        );
        MockHttpServletRequest request = requestFrom("198.51.100.10");

        for (int i = 0; i < 3; i++) {
            limiter.checkLoginAllowed(request, "alice@example.test");
            limiter.recordFailedLogin(request, "alice@example.test");
        }

        RateLimitExceededException thrown = assertThrows(
                RateLimitExceededException.class,
                () -> limiter.checkLoginAllowed(request, "alice@example.test")
        );
        assertTrue(thrown.getRetryAfterSeconds() > 0 && thrown.getRetryAfterSeconds() <= 300);

        // Different account on the same IP is still allowed until the IP cap is hit.
        assertDoesNotThrow(() -> limiter.checkLoginAllowed(request, "bob@example.test"));

        // Advance past the 5-minute window and verify recovery.
        clock.advance(Duration.ofMinutes(5).plusSeconds(1));
        assertDoesNotThrow(() -> limiter.checkLoginAllowed(request, "alice@example.test"));
    }

    @Test
    void successfulLoginClearsAccountFailureCount() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-25T10:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(
                true, 20, 3, Duration.ofMinutes(5), 10, Duration.ofHours(1), 100, false, clock
        );
        MockHttpServletRequest request = requestFrom("198.51.100.20");

        limiter.recordFailedLogin(request, "alice@example.test");
        limiter.recordFailedLogin(request, "alice@example.test");
        limiter.recordSuccessfulLogin(request, "alice@example.test");

        // After success, two more failures must not trigger the limit of 3.
        limiter.recordFailedLogin(request, "alice@example.test");
        limiter.recordFailedLogin(request, "alice@example.test");
        assertDoesNotThrow(() -> limiter.checkLoginAllowed(request, "alice@example.test"));
    }

    @Test
    void enforcesPerIpSprayingLimitAcrossDifferentAccounts() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-25T10:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(
                true, 4, 5, Duration.ofMinutes(5), 10, Duration.ofHours(1), 100, false, clock
        );
        MockHttpServletRequest request = requestFrom("198.51.100.30");

        for (int i = 0; i < 4; i++) {
            limiter.recordFailedLogin(request, "user" + i + "@example.test");
        }

        assertThrows(
                RateLimitExceededException.class,
                () -> limiter.checkLoginAllowed(request, "legit@example.test")
        );
        // Requests from a different client IP remain unaffected.
        assertDoesNotThrow(() -> limiter.checkLoginAllowed(requestFrom("203.0.113.5"), "legit@example.test"));
    }

    @Test
    void enforcesRegistrationRateLimitAndRecovers() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-25T10:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(
                true, 20, 5, Duration.ofMinutes(5), 2, Duration.ofMinutes(10), 100, false, clock
        );
        MockHttpServletRequest request = requestFrom("198.51.100.40");

        assertDoesNotThrow(() -> limiter.checkAndRecordRegistration(request));
        assertDoesNotThrow(() -> limiter.checkAndRecordRegistration(request));
        RateLimitExceededException thrown = assertThrows(
                RateLimitExceededException.class,
                () -> limiter.checkAndRecordRegistration(request)
        );
        assertTrue(thrown.getRetryAfterSeconds() > 0 && thrown.getRetryAfterSeconds() <= 600);

        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        assertDoesNotThrow(() -> limiter.checkAndRecordRegistration(request));
    }

    @Test
    void ignoresForwardedHeaderUnlessTrustedProxyEnabled() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-25T10:00:00Z"));
        AuthRateLimiter untrusted = new AuthRateLimiter(
                true, 20, 5, Duration.ofMinutes(5), 10, Duration.ofHours(1), 100, false, clock
        );
        AuthRateLimiter trusted = new AuthRateLimiter(
                true, 20, 5, Duration.ofMinutes(5), 10, Duration.ofHours(1), 100, true, clock
        );

        MockHttpServletRequest request = requestFrom("10.0.0.1");
        request.addHeader("X-Forwarded-For", "203.0.113.77, 10.0.0.1");

        assertEquals("10.0.0.1", untrusted.resolveClientIp(request));
        assertEquals("203.0.113.77", trusted.resolveClientIp(request));
    }

    @Test
    void boundsTrackedEntriesUnderFlood() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-25T10:00:00Z"));
        AuthRateLimiter limiter = new AuthRateLimiter(
                true, 20, 5, Duration.ofMinutes(5), 10, Duration.ofHours(1), 10, false, clock
        );
        for (int i = 0; i < 50; i++) {
            limiter.recordFailedLogin(requestFrom("203.0.113." + i), "user@example.test");
        }
        // Should remain operational after evictions without throwing.
        assertDoesNotThrow(() -> limiter.checkLoginAllowed(requestFrom("198.51.100.99"), "user@example.test"));
    }

    private static MockHttpServletRequest requestFrom(String remoteAddr) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        return request;
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        private void advance(Duration duration) {
            current.updateAndGet(instant -> instant.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
