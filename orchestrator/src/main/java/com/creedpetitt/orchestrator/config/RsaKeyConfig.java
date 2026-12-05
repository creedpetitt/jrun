package com.creedpetitt.orchestrator.config;

import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.*;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;

@Configuration
public class RsaKeyConfig {

    private static final Path KEY_DIR = Paths.get(System.getProperty("user.home"), ".jrun", "keys");
    private static final Path PRIVATE_KEY_FILE = KEY_DIR.resolve("private.der");
    private static final Path PUBLIC_KEY_FILE = KEY_DIR.resolve("public.der");

    @Bean
    public KeyPair keyPair() throws Exception {
        if (Files.exists(PRIVATE_KEY_FILE) && Files.exists(PUBLIC_KEY_FILE)) {
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            PrivateKey privateKey = keyFactory.generatePrivate(
                    new PKCS8EncodedKeySpec(Files.readAllBytes(PRIVATE_KEY_FILE)));
            PublicKey publicKey = keyFactory.generatePublic(
                    new X509EncodedKeySpec(Files.readAllBytes(PUBLIC_KEY_FILE)));
            return new KeyPair(publicKey, privateKey);
        }

        // First boot; generate once and save to disk
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair pair = generator.generateKeyPair();

        Files.createDirectories(KEY_DIR);
        Files.write(PRIVATE_KEY_FILE, pair.getPrivate().getEncoded());
        Files.write(PUBLIC_KEY_FILE, pair.getPublic().getEncoded());

        return pair;
    }

    @Bean
    public JwtDecoder jwtDecoder(KeyPair keyPair, @Value("${jwt.issuer}") String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withPublicKey((RSAPublicKey) keyPair.getPublic())
                .build();

        decoder.setJwtValidator(
                JwtValidators.createDefaultWithIssuer(issuer)
        );

        return decoder;
    }

    @Bean
    public JwtEncoder jwtEncoder(KeyPair keyPair) {
        JWK jwk = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey((RSAPrivateKey) keyPair.getPrivate())
                .build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(jwk)));
    }
}