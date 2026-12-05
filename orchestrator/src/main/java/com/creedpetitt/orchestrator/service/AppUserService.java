package com.creedpetitt.orchestrator.service;

import com.creedpetitt.orchestrator.exception.UserAlreadyExistsException;
import com.creedpetitt.orchestrator.model.AppUser;
import com.creedpetitt.orchestrator.model.Role;
import com.creedpetitt.orchestrator.repository.AppUserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AppUserService {

    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;

    public AppUserService(AppUserRepository appUserRepository, PasswordEncoder passwordEncoder) {
        this.appUserRepository = appUserRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @PreAuthorize("hasAuthority('SCOPE_ADMIN')")
    public String createUser(String username, String password, Role role) {
        AppUser user = new AppUser();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(password));
        user.setRole(role);

        try {
            return appUserRepository.saveAndFlush(user).getUsername();
        } catch (DataIntegrityViolationException e) {
            throw new UserAlreadyExistsException(
                    "Username already exists: " + username);
        }
    }

}
