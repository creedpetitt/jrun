package com.creedpetitt.orchestrator.service;

import com.creedpetitt.orchestrator.exception.UserAlreadyExistsException;
import com.creedpetitt.orchestrator.model.AppUser;
import com.creedpetitt.orchestrator.model.Role;
import com.creedpetitt.orchestrator.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppUserServiceTest {

    @Mock
    private AppUserRepository repository;

    @Mock
    private PasswordEncoder encoder;

    @InjectMocks
    private AppUserService service;

    @Test
    void shouldCreateUser() {
        when(encoder.encode("password"))
                .thenReturn("hashed-password");

        when(repository.saveAndFlush(any(AppUser.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        String result = service.createUser("creed", "password", Role.USER);

        ArgumentCaptor<AppUser> captor =
                ArgumentCaptor.forClass(AppUser.class);

        verify(repository).saveAndFlush(captor.capture());

        AppUser savedUser = captor.getValue();

        assertEquals("creed", result);
        assertEquals("creed", savedUser.getUsername());
        assertEquals("hashed-password", savedUser.getPassword());
        assertEquals(Role.USER, savedUser.getRole());
    }

    @Test
    void duplicateUser() {
        when(encoder.encode("password"))
                .thenReturn("hashed-password");

        when(repository.saveAndFlush(any(AppUser.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        UserAlreadyExistsException exception = assertThrows(
                UserAlreadyExistsException.class,
                () -> service.createUser("creed", "password", Role.USER)
        );

        assertEquals("Username already exists: creed", exception.getMessage());
    }
}