package com.commerce.identity.service;

import com.commerce.identity.domain.RefreshTokenEntity;
import com.commerce.identity.domain.Role;
import com.commerce.identity.domain.UserEntity;
import com.commerce.identity.dto.AuthResponse;
import com.commerce.identity.dto.LoginRequest;
import com.commerce.identity.dto.RegisterRequest;
import com.commerce.identity.exception.AuthenticationFailedException;
import com.commerce.identity.exception.DuplicateEmailException;
import com.commerce.identity.repository.RefreshTokenRepository;
import com.commerce.identity.repository.UserRepository;
import com.commerce.identity.security.JwtProperties;
import com.commerce.identity.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;

    public AuthService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            JwtProperties jwtProperties) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw new DuplicateEmailException("Email is already registered: " + request.email());
        }

        Role role = request.admin() ? Role.ADMIN : Role.CUSTOMER;
        UserEntity user = new UserEntity(
                UUID.randomUUID(),
                request.email().trim().toLowerCase(),
                passwordEncoder.encode(request.password()),
                request.fullName().trim(),
                role
        );
        userRepository.save(user);
        return issueTokens(user);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        UserEntity user = userRepository.findByEmailIgnoreCase(request.email().trim())
                .orElseThrow(() -> new AuthenticationFailedException("Invalid email or password"));

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new AuthenticationFailedException("Invalid email or password");
        }
        return issueTokens(user);
    }

    @Transactional
    public AuthResponse refresh(String rawRefreshToken) {
        String hash = sha256(rawRefreshToken);
        RefreshTokenEntity existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new AuthenticationFailedException("Invalid refresh token"));

        if (existing.isRevoked() || existing.isExpired()) {
            throw new AuthenticationFailedException("Refresh token is expired or revoked");
        }

        existing.revoke();
        return issueTokens(existing.getUser());
    }

    private AuthResponse issueTokens(UserEntity user) {
        String accessToken = jwtService.generateAccessToken(user);
        String rawRefreshToken = UUID.randomUUID() + "." + UUID.randomUUID();
        RefreshTokenEntity refreshEntity = new RefreshTokenEntity(
                UUID.randomUUID(),
                user,
                sha256(rawRefreshToken),
                Instant.now().plusSeconds(jwtProperties.refreshTokenTtlSeconds())
        );
        refreshTokenRepository.save(refreshEntity);

        return new AuthResponse(
                user.getId(),
                user.getEmail(),
                user.getRole().name(),
                accessToken,
                rawRefreshToken,
                jwtProperties.accessTokenTtlSeconds()
        );
    }

    private static String sha256(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
