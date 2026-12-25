package com.cart.ecom_proj.security;

import com.cart.ecom_proj.exception.RateLimitExceededException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded, thread-safe, in-memory rate limiter for authentication endpoints.
 *
 * <p>Note: Because counters are held in JVM memory, limits are enforced per
 * application instance only. Multi-instance or clustered deployments should
 * enforce rate limits in a shared store (e.g., Redis) or at the API gateway.</p>
 */
@Service
public class AuthRateLimiter {
    private static final String LOGIN_IP_PREFIX = "login-ip:";
    private static final String LOGIN_IP_ACCOUNT_PREFIX = "login-acct:";
    private static final String REGISTER_IP_PREFIX = "register-ip:";
    private static final int CLEANUP_INTERVAL = 256;

    private final boolean enabled;
    private final int maxFailedLoginsPerIp;
    private final int maxFailedLoginsPerAccount;
    private final Duration loginWindow;
    private final int maxRegistrationsPerIp;
    private final Duration registrationWindow;
    private final int maxEntries;
    private final boolean trustProxyHeaders;
    private final Clock clock;

    private final ConcurrentHashMap<String, AttemptWindow> windows = new ConcurrentHashMap<>();
    private final AtomicInteger operations = new AtomicInteger();

    @org.springframework.beans.factory.annotation.Autowired
    public AuthRateLimiter(
            @Value("${shopsphere.security.rate-limit.enabled:true}") boolean enabled,
            @Value("${shopsphere.security.rate-limit.max-failed-logins-per-ip:20}") int maxFailedLoginsPerIp,
            @Value("${shopsphere.security.rate-limit.max-failed-logins-per-account:5}") int maxFailedLoginsPerAccount,
            @Value("${shopsphere.security.rate-limit.login-window-seconds:300}") long loginWindowSeconds,
            @Value("${shopsphere.security.rate-limit.max-registrations-per-ip:10}") int maxRegistrationsPerIp,
            @Value("${shopsphere.security.rate-limit.registration-window-seconds:3600}") long registrationWindowSeconds,
            @Value("${shopsphere.security.rate-limit.max-entries:10000}") int maxEntries,
            @Value("${shopsphere.security.rate-limit.trust-proxy-headers:false}") boolean trustProxyHeaders
    ) {
        this(
                enabled,
                maxFailedLoginsPerIp,
                maxFailedLoginsPerAccount,
                Duration.ofSeconds(loginWindowSeconds),
                maxRegistrationsPerIp,
                Duration.ofSeconds(registrationWindowSeconds),
                maxEntries,
                trustProxyHeaders,
                Clock.systemUTC()
        );
    }

    AuthRateLimiter(
            boolean enabled,
            int maxFailedLoginsPerIp,
            int maxFailedLoginsPerAccount,
            Duration loginWindow,
            int maxRegistrationsPerIp,
            Duration registrationWindow,
            int maxEntries,
            boolean trustProxyHeaders,
            Clock clock
    ) {
        this.enabled = enabled;
        this.maxFailedLoginsPerIp = Math.max(1, maxFailedLoginsPerIp);
        this.maxFailedLoginsPerAccount = Math.max(1, maxFailedLoginsPerAccount);
        this.loginWindow = loginWindow.isNegative() || loginWindow.isZero()
                ? Duration.ofMinutes(5) : loginWindow;
        this.maxRegistrationsPerIp = Math.max(1, maxRegistrationsPerIp);
        this.registrationWindow = registrationWindow.isNegative() || registrationWindow.isZero()
                ? Duration.ofHours(1) : registrationWindow;
        this.maxEntries = Math.max(10, maxEntries);
        this.trustProxyHeaders = trustProxyHeaders;
        this.clock = clock;
    }

    public void checkLoginAllowed(HttpServletRequest request, String normalizedEmail) {
        if (!enabled) {
            return;
        }
        String clientIp = resolveClientIp(request);
        Instant now = clock.instant();
        maybeCleanup(now);

        long retryIp = remainingWaitSeconds(LOGIN_IP_PREFIX + clientIp, maxFailedLoginsPerIp, loginWindow, now);
        long retryAccount = remainingWaitSeconds(
                loginAccountKey(clientIp, normalizedEmail),
                maxFailedLoginsPerAccount,
                loginWindow,
                now
        );
        long retryAfter = Math.max(retryIp, retryAccount);
        if (retryAfter > 0) {
            throw new RateLimitExceededException(
                    "Too many login attempts. Please try again later.",
                    retryAfter
            );
        }
    }

    public void recordFailedLogin(HttpServletRequest request, String normalizedEmail) {
        if (!enabled) {
            return;
        }
        String clientIp = resolveClientIp(request);
        Instant now = clock.instant();
        increment(LOGIN_IP_PREFIX + clientIp, loginWindow, now);
        increment(loginAccountKey(clientIp, normalizedEmail), loginWindow, now);
        ensureBounded(now);
    }

    public void recordSuccessfulLogin(HttpServletRequest request, String normalizedEmail) {
        if (!enabled) {
            return;
        }
        String clientIp = resolveClientIp(request);
        windows.remove(loginAccountKey(clientIp, normalizedEmail));
    }

    public void checkAndRecordRegistration(HttpServletRequest request) {
        if (!enabled) {
            return;
        }
        String clientIp = resolveClientIp(request);
        Instant now = clock.instant();
        maybeCleanup(now);

        String key = REGISTER_IP_PREFIX + clientIp;
        long[] retryAfterHolder = {0L};
        windows.compute(key, (k, existing) -> {
            if (existing == null || isExpired(existing, registrationWindow, now)) {
                return new AttemptWindow(now, 1);
            }
            if (existing.count >= maxRegistrationsPerIp) {
                retryAfterHolder[0] = secondsUntilExpiry(existing, registrationWindow, now);
                return existing;
            }
            return new AttemptWindow(existing.windowStart, existing.count + 1);
        });
        ensureBounded(now);

        if (retryAfterHolder[0] > 0) {
            throw new RateLimitExceededException(
                    "Too many registration attempts. Please try again later.",
                    retryAfterHolder[0]
            );
        }
    }

    public void clear() {
        windows.clear();
    }

    String resolveClientIp(HttpServletRequest request) {
        if (trustProxyHeaders) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                String candidate = forwarded.split(",")[0].trim();
                if (!candidate.isEmpty() && candidate.length() <= 64) {
                    return candidate;
                }
            }
        }
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr == null || remoteAddr.isBlank()) ? "unknown" : remoteAddr;
    }

    private String loginAccountKey(String clientIp, String normalizedEmail) {
        String safeEmail = normalizedEmail == null ? "" : normalizedEmail.trim().toLowerCase(Locale.ROOT);
        return LOGIN_IP_ACCOUNT_PREFIX + clientIp + ":" + safeEmail;
    }

    private long remainingWaitSeconds(String key, int limit, Duration window, Instant now) {
        AttemptWindow existing = windows.get(key);
        if (existing == null) {
            return 0L;
        }
        if (isExpired(existing, window, now)) {
            windows.remove(key, existing);
            return 0L;
        }
        if (existing.count >= limit) {
            return secondsUntilExpiry(existing, window, now);
        }
        return 0L;
    }

    private void increment(String key, Duration window, Instant now) {
        windows.compute(key, (k, existing) -> {
            if (existing == null || isExpired(existing, window, now)) {
                return new AttemptWindow(now, 1);
            }
            return new AttemptWindow(existing.windowStart, existing.count + 1);
        });
    }

    private void maybeCleanup(Instant now) {
        if (operations.incrementAndGet() % CLEANUP_INTERVAL == 0 || windows.size() >= maxEntries) {
            purgeExpired(now);
        }
    }

    private void ensureBounded(Instant now) {
        if (windows.size() <= maxEntries) {
            return;
        }
        purgeExpired(now);
        int overflow = windows.size() - maxEntries;
        if (overflow <= 0) {
            return;
        }
        windows.entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getValue().windowStart))
                .limit(overflow)
                .map(Map.Entry::getKey)
                .forEach(windows::remove);
    }

    private void purgeExpired(Instant now) {
        Iterator<Map.Entry<String, AttemptWindow>> iterator = windows.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, AttemptWindow> entry = iterator.next();
            Duration window = entry.getKey().startsWith(REGISTER_IP_PREFIX)
                    ? registrationWindow
                    : loginWindow;
            if (isExpired(entry.getValue(), window, now)) {
                iterator.remove();
            }
        }
    }

    private static boolean isExpired(AttemptWindow attemptWindow, Duration window, Instant now) {
        return !now.isBefore(attemptWindow.windowStart.plus(window));
    }

    private static long secondsUntilExpiry(AttemptWindow attemptWindow, Duration window, Instant now) {
        long seconds = Duration.between(now, attemptWindow.windowStart.plus(window)).getSeconds();
        return Math.max(1L, seconds + (Duration.between(now, attemptWindow.windowStart.plus(window)).getNano() > 0 ? 1L : 0L));
    }

    private record AttemptWindow(Instant windowStart, int count) {
    }
}
