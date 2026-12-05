package com.creedpetitt.orchestrator.dto;

import com.creedpetitt.orchestrator.model.Role;
import jakarta.validation.constraints.NotBlank;

public record CreateUserRequest (
        @NotBlank String username,
        @NotBlank String password,
        @NotBlank Role role
) {}