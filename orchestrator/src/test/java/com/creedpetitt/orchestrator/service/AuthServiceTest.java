package com.creedpetitt.orchestrator.service;

import com.creedpetitt.orchestrator.dto.LoginRequest;
import com.creedpetitt.orchestrator.dto.TokenResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String ISSUER = "jrun-jwt-test";

    @Mock
    private JwtEncoder jwtEncoder;

    @Mock
    private AuthenticationManager authenticationManager;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(jwtEncoder, authenticationManager, ISSUER);
    }

    @Test
    void shouldAuthenticateAndReturnJwtToken() {
        LoginRequest request = new LoginRequest("creed", "password");
        Authentication authenticated = new UsernamePasswordAuthenticationToken(
                "creed",
                null,
                List.of(new SimpleGrantedAuthority("USER"))
        );
        Jwt encodedJwt = Jwt.withTokenValue("signed-jwt-token")
                .header("alg", "RS256")
                .claim("sub", "creed")
                .build();

        when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                .thenReturn(authenticated);
        when(jwtEncoder.encode(any(JwtEncoderParameters.class)))
                .thenReturn(encodedJwt);

        TokenResponse response = authService.authenticate(request);

        assertEquals("signed-jwt-token", response.accessToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals(Duration.ofDays(30).toSeconds(), response.expiresInSeconds());

        ArgumentCaptor<Authentication> authCaptor = ArgumentCaptor.forClass(Authentication.class);
        verify(authenticationManager).authenticate(authCaptor.capture());
        assertEquals("creed", authCaptor.getValue().getName());
        assertEquals("password", authCaptor.getValue().getCredentials());

        ArgumentCaptor<JwtEncoderParameters> paramsCaptor = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder).encode(paramsCaptor.capture());

        JwtClaimsSet claims = paramsCaptor.getValue().getClaims();
        assertEquals(ISSUER, claims.getClaimAsString("iss"));
        assertEquals("creed", claims.getSubject());
        assertEquals("USER", claims.getClaimAsString("scope"));
        assertNotNull(claims.getIssuedAt());
        assertEquals(claims.getIssuedAt().plus(Duration.ofDays(30)), claims.getExpiresAt());
    }

    @Test
    void shouldJoinMultipleAuthoritiesIntoSpaceDelimitedScope() {
        LoginRequest request = new LoginRequest("admin", "secret");
        Authentication authenticated = new UsernamePasswordAuthenticationToken(
                "admin",
                null,
                List.of(
                        new SimpleGrantedAuthority("ADMIN"),
                        new SimpleGrantedAuthority("USER")
                )
        );
        Jwt encodedJwt = Jwt.withTokenValue("admin-jwt")
                .header("alg", "RS256")
                .claim("sub", "admin")
                .build();

        when(authenticationManager.authenticate(any()))
                .thenReturn(authenticated);
        when(jwtEncoder.encode(any()))
                .thenReturn(encodedJwt);

        authService.authenticate(request);

        ArgumentCaptor<JwtEncoderParameters> paramsCaptor = ArgumentCaptor.forClass(JwtEncoderParameters.class);
        verify(jwtEncoder).encode(paramsCaptor.capture());

        assertEquals("ADMIN USER", paramsCaptor.getValue().getClaims().getClaimAsString("scope"));
    }

    @Test
    void shouldNotEncodeJwtWhenAuthenticationFails() {
        LoginRequest request = new LoginRequest("creed", "wrong-password");

        when(authenticationManager.authenticate(any()))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        assertThrows(BadCredentialsException.class, () -> authService.authenticate(request));

        verifyNoInteractions(jwtEncoder);
    }
}
