package com.creedpetitt.orchestrator.config;

import com.creedpetitt.orchestrator.model.AppUser;
import com.creedpetitt.orchestrator.model.Role;
import com.creedpetitt.orchestrator.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class AdminInitializer {

    @Bean
    public ApplicationRunner initializeAdmin(
            AppUserRepository userRepo,
            PasswordEncoder passwordEncoder,
            @Value("${app.admin.username}") String username,
            @Value("${app.admin.password}") String password) {

        return args -> {
            if (userRepo.existsByRole(Role.ADMIN)) {
                return;
            }

            if (username.isBlank() || password.isBlank()) {
                throw new IllegalStateException(
                        "Initial admin credentials are required"
                );
            }

            AppUser admin = new AppUser();
            admin.setUsername(username);
            admin.setPassword(passwordEncoder.encode(password));
            admin.setRole(Role.ADMIN);

            userRepo.save(admin);
        };
    }
}