# Enterprise Single Product Commerce Platform — Complete Architecture & System Design

> **Domain:** Single-product store selling **Wireless Headphones Pro** (`id = 1`, `₹1,999.00`, initial stock `100`).
> **Stack:** Java 21 LTS, Spring Boot 3.4.3, Spring Cloud 2024.0.1, PostgreSQL 16 (DB-per-service), Flyway, Redis 7, Apache Kafka 3.8 (KRaft), OpenFeign, Resilience4j, Docker Compose.

---

## 1. Functional & Non-Functional Requirements

### 1.1 Functional Requirements
- **Product Catalog:** Single product `Wireless Headphones Pro` (`id = 1`, `price = ₹1,999.00`).
- **Customer:**
  - Register and log in (`CUSTOMER` role) with JWT access & refresh token rotation.
  - View product details and real-time available stock.
  - Place an order with a chosen quantity and idempotency key.
  - Complete simulated payment (`SUCCESS`, `FAIL`, `TIMEOUT`).
  - View own order status and order history.
- **Admin:**
  - Update product price (`PATCH /api/v1/products/1/price`) with audit history (`price_history`).
  - Add or adjust stock (`POST /api/v1/inventory/1/adjust`).
  - View all orders and sales statistics (total orders, confirmed, cancelled, total revenue).

### 1.2 Non-Functional Requirements & Capacity Estimation
- **Zero Overselling (Strong Consistency):** Concurrent requests for the last remaining unit must allow at most one reservation to succeed.
- **Idempotency:** Duplicate `POST /api/v1/orders` (`Idempotency-Key`) or `POST /internal/payments` requests must never double-reserve or double-charge.
- **Availability & Isolation:** No long-lived database transactions across remote HTTP calls; circuit breakers and bounded timeouts protect upstream callers.
- **Baseline Capacity Estimation:**
  - **Reads:** ~100 RPS peak (`GET /api/v1/products/1` served >90% from Redis cache; <5 ms p95).
  - **Writes:** ~10 RPS peak checkout (`POST /api/v1/orders`), bounded by PostgreSQL row lock contention on `product_id = 1`.
  - **Events:** ~10–20 events/sec to Kafka (`order-events`, `payment-events`), easily handled by a single partition with `orderId` as message key for per-order ordering.

---

## 2. High-Level Architecture (HLD)

```mermaid
flowchart TB
    Client["Client (React / Next.js / curl)"] --> GW["API Gateway (:8080)\nJWT Validation • Redis Rate Limiter • Correlation ID"]

    GW --> ID["Identity Service (:8081)\nAuth, BCrypt, JWT + Refresh"]
    GW --> PROD["Product Service (:8082)\nCatalog & Price Audit"]
    GW --> INV["Inventory Service (:8083)\nStock & Reservations"]
    GW --> ORD["Order Service (:8085)\nSaga Orchestrator & Outbox"]
    GW --> PAY["Payment Service (:8084)\nSimulated Payments"]

    ID --> DB_ID[("PostgreSQL\nidentity_db")]
    PROD --> DB_PROD[("PostgreSQL\nproduct_db")]
    PROD <--> REDIS[("Redis 7\nCache-Aside & Rate Limit")]
    INV --> DB_INV[("PostgreSQL\ninventory_db")]
    ORD --> DB_ORD[("PostgreSQL\norder_db + outbox")]
    PAY --> DB_PAY[("PostgreSQL\npayment_db")]

    ORD -- "OpenFeign + Resilience4j" --> PROD
    ORD -- "OpenFeign + Resilience4j" --> INV
    ORD -- "OpenFeign + Resilience4j" --> PAY

    ORD -- "Outbox Relay" --> KAFKA{{"Apache Kafka\norder-events • payment-events"}}
    PAY -- "Payment Events" --> KAFKA
    KAFKA --> NOTIF["Notification Service (:8086)\nIdempotent Consumer + DLT"]
    NOTIF --> DB_NOTIF[("PostgreSQL\nnotification_db")]
```

### Core Architectural Rules
1. **Database per Service:** A single local PostgreSQL container hosts 6 isolated databases (`identity_db`, `product_db`, `inventory_db`, `order_db`, `payment_db`, `notification_db`). No cross-service joins or shared entities.
2. **Gateway Boundary:** External clients only talk to `:8080`. `/internal/**` routes are explicitly blocked (`403 Forbidden`) at the API Gateway.
3. **Header Propagation:** `JwtGatewayFilter` strips any client-supplied `X-User-Id` / `X-User-Role` headers, validates the Bearer JWT, and injects verified identity + `X-Correlation-Id` downstream.

---

## 3. Service Responsibilities

| Service | Port | Database | Core Responsibilities |
| :--- | :--- | :--- | :--- |
| **api-gateway** | `8080` | None (Redis) | Routing, JWT verification, Redis token-bucket rate limiting, correlation ID injection, `/internal/**` blocking. |
| **identity-service** | `8081` | `identity_db` | User registration, BCrypt password hashing, login, JWT access token issuance, SHA-256 hashed refresh token rotation. |
| **product-service** | `8082` | `product_db` | Serves `Wireless Headphones Pro` (`id=1`), Redis cache-aside reads (5m TTL), admin price updates with `price_history` audit & cache eviction. |
| **inventory-service** | `8083` | `inventory_db` | Authoritative `available_qty` & `reserved_qty`, `PESSIMISTIC_WRITE` + `@Version` locking, idempotent reserve/confirm/release, 300s reservation TTL expiry. |
| **payment-service** | `8084` | `payment_db` | Simulated payment execution (`SUCCESS`, `FAIL`, `TIMEOUT`), idempotency key + `order_id` uniqueness, publishes `payment-events` to Kafka. |
| **order-service** | `8085` | `order_db` | Saga orchestrator (`OrderSagaService`), short local DB transactions (`OrderPersistenceService`), OpenFeign + Resilience4j, Transactional Outbox + Kafka relay. |
| **notification-service** | `8086` | `notification_db` | Idempotent Kafka consumer for `order-events` & `payment-events` (`event_id` deduplication) + DLT error handling (`DefaultErrorHandler`). |

---

## 4. Low-Level Design (LLD)

### 4.1 Clean Package Structure (Per Service)
```text
com.commerce.<service>
├── config/          # Security, Redis, Kafka DLT, RateLimiter configs
├── controller/      # Thin REST controllers (validation + delegation only)
├── dto/             # Immutable Java records for API & internal contracts
├── service/         # Business logic & @Transactional boundaries
├── domain/          # JPA entities, enums, state transitions, invariants
├── repository/      # Spring Data JPA repositories (incl. PESSIMISTIC_WRITE)
├── client/          # OpenFeign clients (order-service)
├── messaging/       # Outbox relay & Kafka consumers
└── exception/       # Domain exceptions & @RestControllerAdvice
```

### 4.2 Order State Machine

```mermaid
stateDiagram-v2
    [*] --> CREATED: POST /api/v1/orders
    CREATED --> STOCK_RESERVED: Inventory Reserve OK
    CREATED --> CANCELLED: Insufficient Stock (409) / Inventory Down
    STOCK_RESERVED --> PAYMENT_PENDING: Initiate Payment
    PAYMENT_PENDING --> CONFIRMED: Payment SUCCEEDED + Confirm Stock + Outbox
    PAYMENT_PENDING --> CANCELLED: Payment FAILED + Release Stock (Compensation)
    PAYMENT_PENDING --> PAYMENT_UNKNOWN: Payment TIMEOUT (RetryableException)
```

---

## 5. Database Design (ER Diagram)

Cross-service references are stored as **logical IDs** (`user_id`, `product_id`, `order_id`) without cross-database foreign keys.

```mermaid
erDiagram
    USERS {
        uuid id PK
        varchar email UK
        varchar password_hash
        varchar full_name
        varchar role
        timestamptz created_at
    }
    REFRESH_TOKENS {
        uuid id PK
        uuid user_id FK
        varchar token_hash UK
        timestamptz expires_at
        boolean revoked
    }
    PRODUCTS {
        bigint id PK
        varchar name
        text description
        numeric price_inr
        bigint version
        timestamptz updated_at
    }
    PRICE_HISTORY {
        uuid id PK
        bigint product_id FK
        numeric old_price_inr
        numeric new_price_inr
        varchar changed_by
        timestamptz changed_at
    }
    INVENTORY {
        bigint product_id PK
        int available_qty
        int reserved_qty
        bigint version
        timestamptz updated_at
    }
    STOCK_RESERVATIONS {
        uuid id PK
        uuid order_id UK
        bigint product_id FK
        int quantity
        varchar status
        timestamptz expires_at
    }
    ORDERS {
        uuid id PK
        uuid user_id
        bigint product_id
        int quantity
        numeric unit_price_inr
        numeric total_amount_inr
        varchar status
        varchar idempotency_key UK
        varchar failure_reason
    }
    OUTBOX_EVENTS {
        uuid id PK
        varchar aggregate_type
        uuid aggregate_id
        varchar event_type
        text payload
        varchar status
    }
    PAYMENTS {
        uuid id PK
        uuid order_id UK
        numeric amount_inr
        varchar status
        varchar idempotency_key UK
        varchar failure_reason
    }
    NOTIFICATION_LOGS {
        uuid id PK
        varchar event_id UK
        varchar topic
        varchar message_key
        text payload
    }
```

---

## 6. API Contracts

### 6.1 Public & Authenticated Gateway Endpoints (`:8080`)

| Method & Path | Auth | Role | Description |
| :--- | :--- | :--- | :--- |
| `POST /api/v1/auth/register` | Public | Any | Register `CUSTOMER` or `ADMIN`; returns access + refresh token. |
| `POST /api/v1/auth/login` | Public | Any | Authenticate and issue tokens. |
| `POST /api/v1/auth/refresh` | Public | Any | Rotate refresh token and issue new access token. |
| `GET /api/v1/products/{id}` | Public | Any | Get product details (Redis cached). |
| `PATCH /api/v1/products/{id}/price` | JWT | `ADMIN` | Update price, write `price_history`, evict Redis cache. |
| `GET /api/v1/inventory/{productId}` | Public | Any | View `availableQty` and `reservedQty`. |
| `POST /api/v1/inventory/{productId}/adjust` | JWT | `ADMIN` | Add/subtract available stock. |
| `POST /api/v1/orders` | JWT | `CUSTOMER` | Place order (`Idempotency-Key` header required). |
| `GET /api/v1/orders` | JWT | `CUSTOMER` | List authenticated customer's orders. |
| `GET /api/v1/orders/{id}` | JWT | Owner / `ADMIN` | Get order by ID with ownership check. |
| `GET /api/v1/orders/admin/all` | JWT | `ADMIN` | List all orders. |
| `GET /api/v1/orders/admin/stats` | JWT | `ADMIN` | Sales statistics (total, confirmed, cancelled, revenue). |
| `GET /api/v1/payments/order/{orderId}` | JWT | Any | Lookup payment status by order ID. |

### 6.2 Internal Service-to-Service Endpoints (Blocked at Gateway)
- `GET /internal/products/{id}` — Authoritative product price lookup by `order-service`.
- `POST /internal/inventory/reserve` — Atomic stock reservation (`orderId`, `productId`, `quantity`).
- `POST /internal/inventory/confirm` — Finalize reserved stock on payment success.
- `POST /internal/inventory/release` — Compensating release of reserved stock on failure.
- `POST /internal/payments` — Idempotent payment execution (`orderId`, `amountInr`, `idempotencyKey`, `simulationMode`).

---

## 7. End-to-End Request Flows

### 7.1 Authentication & Gateway Flow
```mermaid
sequenceDiagram
    actor U as User
    participant GW as API Gateway
    participant ID as Identity Service
    participant ORD as Order Service

    U->>GW: POST /api/v1/auth/login
    GW->>ID: Forward login
    ID-->>U: 200 OK (accessToken JWT + refreshToken)
    U->>GW: POST /api/v1/orders (Authorization: Bearer JWT, Idempotency-Key)
    GW->>GW: Validate JWT, strip spoofed X-User-* headers, inject verified X-User-Id & X-User-Role
    GW->>ORD: Forward request with X-User-Id, X-User-Role, X-Correlation-Id
```

### 7.2 Product Read (Cache-Aside) & Admin Price Update
```mermaid
sequenceDiagram
    actor C as Customer
    actor A as Admin
    participant PROD as Product Service
    participant REDIS as Redis
    participant DB as product_db

    C->>PROD: GET /api/v1/products/1
    PROD->>REDIS: Lookup key "products::1"
    alt Cache Hit
        REDIS-->>PROD: Cached ProductResponse
    else Cache Miss
        PROD->>DB: SELECT * FROM products WHERE id = 1
        DB-->>PROD: Row (₹1,999.00)
        PROD->>REDIS: SET "products::1" (TTL 5m)
    end
    PROD-->>C: 200 OK

    A->>PROD: PATCH /api/v1/products/1/price (₹2,199.00)
    PROD->>DB: UPDATE products + INSERT price_history (1 TX)
    PROD->>REDIS: EVICT "products::1"
    PROD-->>A: 200 OK
```

### 7.3 Order Placement, Saga Orchestration & Outbox Relay
```mermaid
sequenceDiagram
    actor C as Customer
    participant GW as API Gateway
    participant ORD as Order Service
    participant PROD as Product Service
    participant INV as Inventory Service
    participant PAY as Payment Service
    participant K as Kafka
    participant NOTIF as Notification Service

    C->>GW: POST /api/v1/orders (Idempotency-Key, qty=2)
    GW->>ORD: Forward + X-User-Id
    ORD->>ORD: Check idempotency_key
    ORD->>PROD: GET /internal/products/1 (fetch ₹1,999.00)
    ORD->>ORD: TX1: Save Order (CREATED)
    ORD->>INV: POST /internal/inventory/reserve (PESSIMISTIC_WRITE)
    INV-->>ORD: 200 OK (Reserved)
    ORD->>ORD: TX2: Update Order -> STOCK_RESERVED -> PAYMENT_PENDING
    ORD->>PAY: POST /internal/payments (key="pay-"+orderId)
    alt Payment SUCCEEDED
        PAY->>K: Publish payment-events
        PAY-->>ORD: 200 OK (SUCCEEDED)
        ORD->>INV: POST /internal/inventory/confirm
        ORD->>ORD: TX3: Order -> CONFIRMED + INSERT outbox_events (PENDING)
        ORD-->>C: 201 Created (CONFIRMED)
        ORD->>K: OutboxRelayScheduler publishes OrderConfirmed
        K->>NOTIF: Consume order-events & payment-events (dedup by eventId)
    else Payment FAILED
        PAY-->>ORD: 200 OK (FAILED)
        ORD->>INV: POST /internal/inventory/release (Compensation)
        ORD->>ORD: TX3: Order -> CANCELLED + INSERT outbox_events (PENDING)
        ORD-->>C: 201 Created (CANCELLED)
    else Payment TIMEOUT
        PAY--xORD: ReadTimeout / RetryableException
        ORD->>ORD: TX3: Order -> PAYMENT_UNKNOWN + INSERT outbox_events
        ORD-->>C: 201 Created (PAYMENT_UNKNOWN)
    end
```

---

## 8. Failure Scenarios & Mitigations

| Failure Scenario | Root Cause / Risk | Implemented Mitigation |
| :--- | :--- | :--- |
| **Last-item race condition** | Two customers buy the last unit simultaneously | `InventoryRepository.findByIdForUpdate` acquires `SELECT ... FOR UPDATE` (`PESSIMISTIC_WRITE`) + `@Version`; second request gets `409 Conflict`. |
| **Payment failure** | Card declined after stock was reserved | Saga calls `POST /internal/inventory/release` to return `reserved_qty` to `available_qty` and marks order `CANCELLED`. |
| **Payment timeout** | Network timeout leaves payment outcome unknown | Caught as `RetryableException`; order marked `PAYMENT_UNKNOWN` instead of blindly releasing stock or double-charging. |
| **Duplicate order / payment** | Client or network retries `POST /orders` or `/payments` | Unique `idempotency_key` constraints on `orders` and `payments` return the original response immediately. |
| **Order Service crash mid-Saga** | Stock remains `RESERVED` if orchestrator dies | `InventoryService.expireStaleReservations()` runs every 30s and releases `RESERVED` rows past `expires_at` (300s). |
| **Kafka duplicate or poison message** | At-least-once delivery or malformed JSON | `CommerceEventConsumer` deduplicates via `notification_logs.event_id`; `DefaultErrorHandler` retries twice then routes to `.DLT`. |

---

## 9. Architecture Decision Records (ADRs)

1. **ADR-001: Database-per-Service on Single PostgreSQL Instance (Local)** — Enforces service boundaries and prevents cross-service joins while keeping local Docker resource usage minimal.
2. **ADR-002: Orchestrated Saga over Choreography** — Centralizes checkout state transitions and compensation in `OrderSagaService`, making failure paths explicit and easy to reason about.
3. **ADR-003: Short Local Transactions (No DB Lock Across HTTP)** — `OrderPersistenceService` commits each state transition independently so slow downstream HTTP calls never exhaust HikariCP connections.
4. **ADR-004: Transactional Outbox** — `orders` and `outbox_events` commit in the same ACID transaction; `OutboxRelayScheduler` guarantees reliable Kafka publishing even if Kafka is temporarily down.
5. **ADR-005: Redis Cache-Aside for Product Reads Only** — Product metadata is read-heavy and tolerates brief caching; stock and order states always read/write PostgreSQL directly.
6. **ADR-006: Gateway-Terminated JWT** — `api-gateway` validates JWTs once at the edge and propagates trusted `X-User-Id` / `X-User-Role` headers while stripping any client-spoofed headers.

---

## 10. Test Strategy & Observability

- **Unit Tests (JUnit 5 + Mockito):**
  - `AuthServiceTest`: registration, duplicate email `409`, login.
  - `ProductServiceTest`: missing product `404`, price update + audit history.
  - `InventoryServiceTest`: last-item overselling prevention, idempotent reserve.
  - `PaymentServiceTest`: duplicate idempotency key prevention, simulated `FAIL`.
  - `OrderSagaServiceTest`: happy path, insufficient stock, payment failure compensation, duplicate order idempotency.
  - `CommerceEventConsumerTest`: idempotent Kafka event deduplication.
  - `JwtGatewayFilterTest`: `/internal/**` blocking, missing JWT `401`, spoofed header stripping.
- **Observability:**
  - Spring Boot Actuator (`/actuator/health/liveness`, `/actuator/health/readiness`, `/actuator/metrics`, `/actuator/prometheus`).
  - `X-Correlation-Id` generated/propagated by `api-gateway` and included in log patterns.

---

## 11. AWS Deployment Architecture

```mermaid
flowchart TB
    Users["Users"] --> ALB["Application Load Balancer (HTTPS)"]
    ALB --> ECS_GW["ECS Fargate: api-gateway"]
    ECS_GW --> ECS_SVC["ECS Fargate: 6 Backend Services\n(Private Subnets)"]
    ECS_SVC --> RDS["Amazon RDS PostgreSQL (Multi-AZ)"]
    ECS_SVC --> REDIS_AWS["Amazon ElastiCache (Redis)"]
    ECS_SVC --> MSK["Amazon MSK (Kafka) / SQS+SNS"]
    ECS_SVC --> CW["Amazon CloudWatch (Logs & Metrics)"]
    ECR["Amazon ECR"] -. "Images" .-> ECS_SVC
```

- **Cost Optimization Note:** Locally, Docker Compose runs all 7 services + PostgreSQL + Redis + Kafka for \$0. On AWS, **Amazon MSK** has significant baseline hourly cost; for low-to-medium traffic, replacing Kafka with **Amazon SQS + SNS** reduces fixed infrastructure cost while preserving asynchronous event delivery.
