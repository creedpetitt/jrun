package com.creedpetitt.orchestrator.repository;

import com.creedpetitt.orchestrator.model.AppUser;
import com.creedpetitt.orchestrator.model.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AppUserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByUsername(String username);
    boolean existsByRole(Role role);
}