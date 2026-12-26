# Enterprise Single Product Commerce Platform — Flow Diagrams

> **Note:** Mermaid diagrams below render automatically on GitHub and in IDEs with Mermaid support (e.g. VS Code extension `bierner.markdown-mermaid`). ASCII diagrams are included below each section so every flow is readable in any editor.

---

## 1. High-Level Architecture Flow

```mermaid
flowchart TB
    Client["Client (React / Next.js / curl)"] --> GW["API Gateway :8080 (JWT + Rate Limit)"]

    GW --> ID["Identity Service :8081"]
    GW --> PROD["Product Service :8082"]
    GW --> INV["Inventory Service :8083"]
    GW --> ORD["Order Service :8085"]
    GW --> PAY["Payment Service :8084"]

    ID --> DB_ID[("identity_db")]
    PROD --> DB_PROD[("product_db")]
    PROD <--> REDIS[("Redis 7")]
    INV --> DB_INV[("inventory_db")]
    ORD --> DB_ORD[("order_db")]
    PAY --> DB_PAY[("payment_db")]

    ORD --> PROD
    ORD --> INV
    ORD --> PAY

    ORD --> KAFKA["Apache Kafka"]
    PAY --> KAFKA
    KAFKA --> NOTIF["Notification Service :8086"]
    NOTIF --> DB_NOTIF[("notification_db")]
```

```text
Client (React / Next.js / curl)
  |
  v
[API Gateway :8080]  -- JWT Validation, Redis Rate Limit, X-Correlation-Id
  |---> [Identity Service :8081]      --> (identity_db)
  |---> [Product Service :8082]       --> (product_db) <--> [Redis 7]
  |---> [Inventory Service :8083]     --> (inventory_db)
  |---> [Payment Service :8084]       --> (payment_db) ----> [Kafka]
  |---> [Order Service :8085]         --> (order_db + outbox) ---> [Kafka]
          |--- OpenFeign ---> Product / Inventory / Payment
                                                             [Kafka] ---> [Notification :8086] --> (notification_db)
```

---

## 2. Authentication & Gateway JWT Flow

```mermaid
sequenceDiagram
    actor U as User
    participant GW as API Gateway
    participant ID as Identity Service
    participant ORD as Order Service

    U->>GW: POST /api/v1/auth/login
    GW->>ID: Forward login
    ID-->>U: 200 OK (accessToken + refreshToken)
    U->>GW: POST /api/v1/orders (Bearer JWT)
    GW->>GW: Validate JWT, strip spoofed headers, inject X-User-Id & X-User-Role
    GW->>ORD: Forward with X-User-Id, X-User-Role, X-Correlation-Id
```

```text
1. User  --[POST /api/v1/auth/login]--> API Gateway --> Identity Service
2. User <--[200 OK: JWT + RefreshToken]-- Identity Service
3. User  --[POST /api/v1/orders + Bearer JWT + Idempotency-Key]--> API Gateway
4. API Gateway:
     - Blocks /internal/** (403)
     - Validates JWT signature & expiry (401 if invalid)
     - Strips spoofed X-User-Id / X-User-Role headers
     - Injects verified X-User-Id, X-User-Role, X-Correlation-Id
5. API Gateway --> Order Service
```

---

## 3. Product Read (Redis Cache-Aside) & Admin Price Update Flow

```mermaid
sequenceDiagram
    actor C as Customer
    actor A as Admin
    participant PROD as Product Service
    participant REDIS as Redis
    participant DB as product_db

    C->>PROD: GET /api/v1/products/1
    PROD->>REDIS: Lookup products::1
    alt Cache Hit
        REDIS-->>PROD: Cached ProductResponse
    else Cache Miss
        PROD->>DB: SELECT * FROM products WHERE id = 1
        DB-->>PROD: Row (1999.00)
        PROD->>REDIS: SET products::1 (TTL 5m)
    end
    PROD-->>C: 200 OK

    A->>PROD: PATCH /api/v1/products/1/price
    PROD->>DB: UPDATE products + INSERT price_history
    PROD->>REDIS: EVICT products::1
    PROD-->>A: 200 OK
```

```text
Customer Read:
  GET /api/v1/products/1 --> Product Service --> Redis ("products::1")
     |-- HIT  --> Return cached JSON (<5ms)
     |-- MISS --> Query product_db --> Store in Redis (TTL 5m) --> Return JSON

Admin Price Update:
  PATCH /api/v1/products/1/price (X-User-Role: ADMIN)
     --> Product Service --> TX: UPDATE products + INSERT price_history
     --> Evict Redis ("products::1") --> 200 OK
```

---

## 4. Order Placement, Saga Orchestration & Outbox Relay Flow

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
    ORD->>PROD: GET /internal/products/1
    ORD->>ORD: TX1: Save Order (CREATED)
    ORD->>INV: POST /internal/inventory/reserve
    INV-->>ORD: 200 OK (Reserved)
    ORD->>ORD: TX2: STOCK_RESERVED -> PAYMENT_PENDING
    ORD->>PAY: POST /internal/payments
    alt Payment SUCCEEDED
        PAY->>K: Publish payment-events
        PAY-->>ORD: 200 OK (SUCCEEDED)
        ORD->>INV: POST /internal/inventory/confirm
        ORD->>ORD: TX3: CONFIRMED + outbox_events
        ORD-->>C: 201 Created (CONFIRMED)
        ORD->>K: OutboxRelayScheduler -> order-events
        K->>NOTIF: Consume & deduplicate by eventId
    else Payment FAILED
        PAY-->>ORD: 200 OK (FAILED)
        ORD->>INV: POST /internal/inventory/release
        ORD->>ORD: TX3: CANCELLED + outbox_events
        ORD-->>C: 201 Created (CANCELLED)
    else Payment TIMEOUT
        PAY--xORD: RetryableException
        ORD->>ORD: TX3: PAYMENT_UNKNOWN + outbox_events
        ORD-->>C: 201 Created (PAYMENT_UNKNOWN)
    end
```

```text
POST /api/v1/orders (Idempotency-Key, qty=2)
  |--> Duplicate idempotency_key? --> Return existing Order immediately
  |--> GET /internal/products/1   --> Fetch authoritative price (1999.00)
  |--> TX1: Save Order (CREATED)
  |--> POST /internal/inventory/reserve (SELECT ... FOR UPDATE)
         |-- 409 Insufficient Stock --> TX2: CANCELLED + Outbox --> Return
         |-- 200 OK                 --> TX2: STOCK_RESERVED -> PAYMENT_PENDING
  |--> POST /internal/payments (idempotencyKey = "pay-" + orderId)
         |-- SUCCEEDED --> POST /internal/inventory/confirm
         |                 TX3: CONFIRMED + Outbox ("OrderConfirmed")
         |-- FAILED    --> POST /internal/inventory/release (Compensation)
         |                 TX3: CANCELLED + Outbox ("OrderCancelled")
         |-- TIMEOUT   --> TX3: PAYMENT_UNKNOWN + Outbox ("OrderPaymentUnknown")
  |--> OutboxRelayScheduler (every 3s) --> Kafka ("order-events")
  |--> Notification Service consumes & deduplicates by event_id
```

---

## 5. Order State Machine

```mermaid
stateDiagram-v2
    [*] --> CREATED
    CREATED --> STOCK_RESERVED: Reserve OK
    CREATED --> CANCELLED: Insufficient Stock
    STOCK_RESERVED --> PAYMENT_PENDING: Call Payment
    PAYMENT_PENDING --> CONFIRMED: Payment SUCCEEDED
    PAYMENT_PENDING --> CANCELLED: Payment FAILED + Release Stock
    PAYMENT_PENDING --> PAYMENT_UNKNOWN: Payment TIMEOUT
```

```text
[*] --> CREATED
         |---> CANCELLED (Insufficient Stock / Inventory Unavailable)
         |---> STOCK_RESERVED --> PAYMENT_PENDING
                                     |---> CONFIRMED (Payment SUCCEEDED + Inventory Confirmed)
                                     |---> CANCELLED (Payment FAILED + Inventory Released)
                                     |---> PAYMENT_UNKNOWN (Payment TIMEOUT -> Pending Reconciliation)
```
