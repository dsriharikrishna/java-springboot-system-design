# Enterprise Single Product Commerce Platform

An enterprise-grade **Java 21 + Spring Boot 3.4 + Spring Cloud 2024.0** microservices platform built around a single-product domain: **Wireless Headphones Pro** (`id = 1`, `₹1,999.00`, initial stock `100`).

## Architecture

- **API Gateway (`:8080`)**: Spring Cloud Gateway, JWT validation, Redis rate limiting, correlation ID injection (`X-Correlation-Id`), blocks `/internal/**`.
- **Identity Service (`:8081`)**: Registration, login, BCrypt hashing, JWT access + refresh token rotation, `CUSTOMER` & `ADMIN` RBAC (`identity_db`).
- **Product Service (`:8082`)**: Product catalog & price history, Redis cache-aside with TTL & invalidation on admin price update (`product_db`).
- **Inventory Service (`:8083`)**: Pessimistic locking (`SELECT ... FOR UPDATE`) + `@Version` optimistic locking, atomic reserve/confirm/release, TTL reservation expiry (`inventory_db`).
- **Payment Service (`:8084`)**: Simulated payment (`SUCCESS`, `FAIL`, `TIMEOUT`), idempotency key deduplication, Kafka `payment-events` (`payment_db`).
- **Order Service (`:8085`)**: Saga orchestrator (no DB transaction held open across HTTP calls), OpenFeign + Resilience4j, Transactional Outbox + Kafka relay (`order_db`).
- **Notification Service (`:8086`)**: Idempotent Kafka consumer for `order-events` and `payment-events` (`notification_db`).

## Quickstart (Docker Compose)

```bash
docker compose up --build
```

## Key API Flow (via API Gateway `:8080`)

1. **Register / Login:** `POST /api/v1/auth/register` or `POST /api/v1/auth/login`
2. **View Product & Stock:** `GET /api/v1/products/1` and `GET /api/v1/inventory/1`
3. **Place Order (Customer JWT + `Idempotency-Key`):**
   ```bash
   curl -X POST http://localhost:8080/api/v1/orders \
     -H "Authorization: Bearer <TOKEN>" \
     -H "Idempotency-Key: order-req-001" \
     -H "Content-Type: application/json" \
     -d '{"productId": 1, "quantity": 2, "paymentSimulationMode": "SUCCESS"}'
   ```
4. **Admin Actions (Admin JWT):**
   - Update price: `PATCH /api/v1/products/1/price`
   - Adjust stock: `POST /api/v1/inventory/1/adjust`
   - Sales stats: `GET /api/v1/orders/admin/stats`

## Documentation

See [docs/architecture-and-design.md](docs/architecture-and-design.md) for FRs, NFRs, capacity estimation, HLD/LLD, sequence diagrams, failure scenarios, ADRs, test strategy, and AWS deployment mapping.
