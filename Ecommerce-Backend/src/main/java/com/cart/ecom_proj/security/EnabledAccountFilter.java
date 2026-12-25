package com.cart.ecom_proj.security;

import com.cart.ecom_proj.controller.AuthController;
import com.cart.ecom_proj.exception.ProblemDetailsWriter;
import com.cart.ecom_proj.repo.CustomerAccountRepo;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class EnabledAccountFilter extends OncePerRequestFilter {
    private final CustomerAccountRepo accountRepo;
    private final ObjectMapper objectMapper;

    public EnabledAccountFilter(CustomerAccountRepo accountRepo, ObjectMapper objectMapper) {
        this.accountRepo = accountRepo;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)
                && authentication.getPrincipal() instanceof UserDetails userDetails) {
            var account = accountRepo.findByEmailIgnoreCase(userDetails.getUsername());
            HttpSession session = request.getSession(false);
            Integer sessionVersion = session != null
                    ? (Integer) session.getAttribute(AuthController.SESSION_VERSION_ATTRIBUTE)
                    : null;
            boolean sessionCurrent = account.isPresent()
                    && sessionVersion != null
                    && sessionVersion.equals(account.get().getSessionVersion());
            boolean stillAuthorized = account.isPresent()
                    && account.get().isEnabled()
                    && sessionCurrent
                    && authentication.getAuthorities().contains(
                    new SimpleGrantedAuthority("ROLE_" + account.get().getRole().name())
            );
            if (!stillAuthorized) {
                new SecurityContextLogoutHandler().logout(request, response, authentication);
                String detail = account.isPresent() && account.get().isEnabled() && !sessionCurrent
                        ? "Session expired. Please sign in again."
                        : "Account is unavailable.";
                ProblemDetailsWriter.write(
                        objectMapper,
                        request,
                        response,
                        HttpStatus.UNAUTHORIZED,
                        detail,
                        "account-unavailable"
                );
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
