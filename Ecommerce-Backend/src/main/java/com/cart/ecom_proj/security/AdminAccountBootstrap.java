package com.cart.ecom_proj.security;

import com.cart.ecom_proj.model.AccountRole;
import com.cart.ecom_proj.model.CustomerAccount;
import com.cart.ecom_proj.repo.CustomerAccountRepo;
import com.cart.ecom_proj.validation.BcryptPasswordValidator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Locale;

@Configuration
public class AdminAccountBootstrap {
    @Bean
    ApplicationRunner bootstrapAdmin(
            CustomerAccountRepo accountRepo,
            PasswordEncoder passwordEncoder,
            @Value("${shopsphere.admin.email:}") String configuredEmail,
            @Value("${shopsphere.admin.password:}") String configuredPassword
    ) {
        return args -> {
            String email = configuredEmail.trim().toLowerCase(Locale.ROOT);
            String password = configuredPassword;
            if (email.isEmpty() && password.isEmpty()) {
                return;
            }
            if (email.isEmpty()
                    || !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
                    || !BcryptPasswordValidator.isValidPassword(password)) {
                throw new IllegalStateException(
                        "Set both SHOPSPHERE_ADMIN_EMAIL and a SHOPSPHERE_ADMIN_PASSWORD (min 12 chars, max 72 UTF-8 bytes)."
                );
            }

            // If an administrator account already exists for this email, startup leaves its credentials unchanged.
            var existing = accountRepo.findByEmailIgnoreCase(email);
            if (existing.isPresent()) {
                if (existing.get().getRole() != AccountRole.ADMIN) {
                    throw new IllegalStateException("Configured administrator email is already a customer account.");
                }
                return;
            }

            CustomerAccount admin = new CustomerAccount();
            admin.setFullName("ShopSphere Administrator");
            admin.setEmail(email);
            admin.setPasswordHash(passwordEncoder.encode(password));
            admin.setRole(AccountRole.ADMIN);
            accountRepo.save(admin);
        };
    }
}
