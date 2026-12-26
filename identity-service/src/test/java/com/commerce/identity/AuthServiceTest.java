package com.commerce.identity;

import com.commerce.identity.domain.Role;
import com.commerce.identity.domain.UserEntity;
import com.commerce.identity.dto.AuthResponse;
import com.commerce.identity.dto.LoginRequest;
import com.commerce.identity.dto.RegisterRequest;
import com.commerce.identity.exception.DuplicateEmailException;
import com.commerce.identity.repository.RefreshTokenRepository;
import com.commerce.identity.repository.UserRepository;
import com.commerce.identity.security.JwtProperties;
import com.commerce.identity.security.JwtService;
import com.commerce.identity.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private AuthService authService;
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        JwtProperties props = new JwtProperties("test-secret-key-must-be-at-least-32-bytes-long", 900, 604800);
        JwtService jwtService = new JwtService(props);
        authService = new AuthService(userRepository, refreshTokenRepository, passwordEncoder, jwtService, props);
    }

    @Test
    void registerSuccessIssuesJwtAndRefreshToken() {
        when(userRepository.existsByEmailIgnoreCase("user@example.com")).thenReturn(false);
        when(userRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(refreshTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse response = authService.register(new RegisterRequest("user@example.com", "Password123!", "Hari", false));

        assertEquals("CUSTOMER", response.role());
        assertNotNull(response.accessToken());
        assertNotNull(response.refreshToken());
    }

    @Test
    void registerDuplicateEmailThrowsConflict() {
        when(userRepository.existsByEmailIgnoreCase("user@example.com")).thenReturn(true);

        assertThrows(DuplicateEmailException.class, () ->
                authService.register(new RegisterRequest("user@example.com", "Password123!", "Hari", false)));
    }

    @Test
    void loginValidCredentialsSucceeds() {
        UserEntity user = new UserEntity(UUID.randomUUID(), "admin@example.com",
                passwordEncoder.encode("AdminPass123!"), "Admin", Role.ADMIN);
        when(userRepository.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(user));
        when(refreshTokenRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        AuthResponse response = authService.login(new LoginRequest("admin@example.com", "AdminPass123!"));

        assertEquals("ADMIN", response.role());
        assertNotNull(response.accessToken());
    }
}
