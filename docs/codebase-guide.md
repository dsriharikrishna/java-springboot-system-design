# Codebase Walkthrough & Developer Guide

This guide explains where to start reading the codebase, how requests and inter-service communications flow, what each layer/file does (compared with Node.js/Express), and why Swagger/OpenAPI is included.

---

## 1. Where to Start (Reading & Booting Order)

Read the repository in this order:

1. **Infrastructure & Build Wiring**
   - `pom.xml` — Parent Maven POM (Java 21, Spring Boot `3.4.3`, Spring Cloud `2024.0.1`, all 7 modules).
   - `docker-compose.yml` — Runs PostgreSQL 16, Redis 7, Apache Kafka 3.8, and all 7 microservices with ports and environment variables.
   - `docker/postgres/init-databases.sql` — Creates the 6 isolated databases (`identity_db`, `product_db`, `inventory_db`, `order_db`, `payment_db`, `notification_db`).
2. **Entry Point (`api-gateway` on `:8080`)**
   - `api-gateway/src/main/resources/application.yml` — Maps external URL paths to downstream services and configures Redis rate limiting.
   - `api-gateway/src/main/java/com/commerce/gateway/filter/JwtGatewayFilter.java` — Blocks `/internal/**` (`403`), validates JWTs (`401`), strips spoofed `X-User-*` headers, and injects verified `X-User-Id`, `X-User-Role`, and `X-Correlation-Id`.
3. **Simplest Service (`product-service` on `:8082`)**
   - Best starting point: 1 entity, 1 controller, 1 service, Flyway seed migration, and Redis cache-aside.
4. **Checkout & Distributed Saga (`order-service` `:8085` → `inventory-service` `:8083` → `payment-service` `:8084` → `notification-service` `:8086`)**
   - Start at `OrderController.java` and trace into `OrderSagaService.java` and `OutboxRelayScheduler.java`.

---

## 2. Mapping & Service-to-Service Communication

### 2.1 External URL Mapping (`api-gateway` → Service Controllers)
In Express.js, you mount routers with `app.use('/api/v1/orders', orderRouter)`. Here, `api-gateway/src/main/resources/application.yml` routes traffic at the edge:

| Path Prefix | Target Service | Port | Controller |
| :--- | :--- | :--- | :--- |
| `/api/v1/auth/**` | `identity-service` | `8081` | `AuthController.java` |
| `/api/v1/products/**` | `product-service` | `8082` | `ProductController.java` |
| `/api/v1/inventory/**` | `inventory-service` | `8083` | `InventoryController.java` |
| `/api/v1/payments/**` | `payment-service` | `8084` | `PaymentController.java` |
| `/api/v1/orders/**` | `order-service` | `8085` | `OrderController.java` |

Inside each service, `@RestController` + `@GetMapping` / `@PostMapping` / `@PatchMapping` maps HTTP methods and paths to Java methods.

### 2.2 Synchronous Inter-Service Communication (OpenFeign + Resilience4j)
During checkout, `order-service` calls other services synchronously using **OpenFeign** (declarative HTTP clients—like a typed `axios` interface):
- `ProductClient.java` → `GET /internal/products/{id}` (fetch authoritative price)
- `InventoryClient.java` → `POST /internal/inventory/reserve`, `/confirm`, `/release`
- `PaymentClient.java` → `POST /internal/payments`

Timeouts (`connectTimeout: 2000`, `readTimeout: 4000`), retries, and circuit breakers are configured in `order-service/src/main/resources/application.yml`.

### 2.3 Asynchronous Communication (Transactional Outbox + Kafka)
`order-service` never calls `notification-service` over HTTP:
1. `OrderPersistenceService.java` updates `orders` and inserts into `outbox_events` in the **same PostgreSQL transaction**.
2. `OutboxRelayScheduler.java` polls `PENDING` outbox rows every 3 seconds and publishes them to Kafka topic `order-events`.
3. `PaymentService.java` publishes payment outcomes to Kafka topic `payment-events`.
4. `CommerceEventConsumer.java` (`notification-service`) consumes both topics and deduplicates using `notification_logs.event_id`. Failed messages retry twice and route to `.DLT` via `KafkaErrorHandlingConfig.java`.

---

## 3. File-by-File Structure (Compared with Express.js)

Every business service follows the same layered package layout under `src/main/java/com/commerce/<service>/`:

| Package / File | Spring Boot Role | Express / Node.js Equivalent |
| :--- | :--- | :--- |
| `controller/*Controller.java` | HTTP endpoints, `@Valid` request validation, `X-User-Role` checks | Express `router` + Zod/Joi validation middleware |
| `dto/*Request.java`, `*Response.java` | Immutable Java `record`s for API boundaries (never expose JPA entities) | TypeScript request/response DTO types |
| `service/*Service.java` | Business logic and `@Transactional` boundaries | Service layer modules |
| `domain/*Entity.java` | JPA entities mapped to PostgreSQL tables + domain invariants | Prisma / TypeORM models |
| `repository/*Repository.java` | Spring Data JPA interfaces (e.g., `@Lock(PESSIMISTIC_WRITE)`) | Prisma / Knex data access queries |
| `db/migration/V1__*.sql` | Flyway SQL migrations executed automatically on startup | Prisma Migrate / Knex migrations |
| `exception/GlobalExceptionHandler.java` | `@RestControllerAdvice` converting exceptions to JSON `400`/`404`/`409` | Express `(err, req, res, next)` error middleware |
| `config/*Config.java` | Spring configuration (Security, Redis cache, Kafka DLT, RateLimiter) | App middleware & client setup |

---

## 4. Why We Added Swagger (OpenAPI)

`springdoc-openapi-starter-webmvc-ui` is configured in `identity-service`, `product-service`, `inventory-service`, `payment-service`, and `order-service` for three reasons:

1. **Interactive API Testing:** Generates a live Swagger UI (`/swagger-ui.html`) and OpenAPI 3 JSON spec (`/v3/api-docs`) directly from your `@RestController` annotations and Java `record` DTOs.
2. **Contract Visibility:** Frontend clients (React/Next.js) and reviewers can inspect exact request/response schemas, Jakarta validation rules (`@NotNull`, `@Min`, `@Email`), and HTTP status codes without reading source code.
3. **Zero Manual Maintenance:** Docs stay in sync with the code automatically on every build.

### Local Swagger UI URLs (when running)
- Identity Service: `http://localhost:8081/swagger-ui.html`
- Product Service: `http://localhost:8082/swagger-ui.html`
- Inventory Service: `http://localhost:8083/swagger-ui.html`
- Payment Service: `http://localhost:8084/swagger-ui.html`
- Order Service: `http://localhost:8085/swagger-ui.html`

---

## 5. Quick Run & Test Commands

```bash
# Run all unit tests across all 7 services
mvn -B test

# Start the entire platform (PostgreSQL, Redis, Kafka + 7 services)
docker compose up --build
```
