package com.commerce.gateway;

import com.commerce.gateway.filter.JwtGatewayFilter;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtGatewayFilterTest {

    private static final String SECRET = "test-secret-key-must-be-at-least-32-bytes-long";
    private JwtGatewayFilter filter;

    @BeforeEach
    void setUp() {
        filter = new JwtGatewayFilter(SECRET);
    }

    @Test
    void blocksInternalRoutesFromExternalClients() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/internal/inventory/reserve").build());
        filter.filter(exchange, ex -> Mono.empty()).block();
        assertEquals(HttpStatus.FORBIDDEN, exchange.getResponse().getStatusCode());
    }

    @Test
    void rejectsProtectedRouteWithoutBearerToken() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/v1/orders").build());
        filter.filter(exchange, ex -> Mono.empty()).block();
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
    }

    @Test
    void injectsVerifiedUserHeadersOnValidJwt() {
        String userId = UUID.randomUUID().toString();
        String token = Jwts.builder()
                .subject(userId)
                .claim("role", "CUSTOMER")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();

        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/orders")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("X-User-Role", "ADMIN") // spoofed header must be stripped
                        .build()
        );

        GatewayFilterChain chain = mutated -> {
            assertEquals(userId, mutated.getRequest().getHeaders().getFirst("X-User-Id"));
            assertEquals("CUSTOMER", mutated.getRequest().getHeaders().getFirst("X-User-Role"));
            assertNotNull(mutated.getRequest().getHeaders().getFirst("X-Correlation-Id"));
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();
    }
}
