package com.creedpetitt.orchestrator.controller;

import com.creedpetitt.orchestrator.dto.CreateUserRequest;
import com.creedpetitt.orchestrator.service.AppUserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/user")
public class AppUserController {

    private final AppUserService appUserService;

    public AppUserController(AppUserService appUserService) {
        this.appUserService = appUserService;
    }

    @PostMapping("/register")
    public ResponseEntity<String> createUser(@Valid @RequestBody CreateUserRequest user) {
        String username = appUserService.createUser(user.username(), user.password(), user.role());
        return ResponseEntity.status(HttpStatus.CREATED).body(username);
    }
}
