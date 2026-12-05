package com.creedpetitt.orchestrator.service;

import com.creedpetitt.orchestrator.dto.LoginRequest;
import com.creedpetitt.orchestrator.dto.TokenResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private static final long TOKEN_TTL_DAYS = 30;

    private final JwtEncoder jwtEncoder;
    private final AuthenticationManager authenticationManager;
    private final String issuer;

    public AuthService(
            JwtEncoder jwtEncoder,
            AuthenticationManager authenticationManager,
            @Value("${jwt.issuer}") String issuer) {
        this.jwtEncoder = jwtEncoder;
        this.authenticationManager = authenticationManager;
        this.issuer = issuer;
    }

    public TokenResponse authenticate(LoginRequest req) {
        Authentication auth = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        req.username(), req.password()
                )
        );

        Instant now = Instant.now();
        long expiresInSeconds = Duration.ofDays(TOKEN_TTL_DAYS).toSeconds();

        String scope = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.joining(" "));

        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(now.plusSeconds(expiresInSeconds))
                .subject(auth.getName())
                .claim("scope", scope)
                .build();

        String jwt = jwtEncoder
                .encode(JwtEncoderParameters.from(claims))
                .getTokenValue();

        return new TokenResponse(jwt, expiresInSeconds);
    }
}