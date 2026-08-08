# Ledger — Payment Processing Engine

> This file is the authoritative guide for any AI coding agent (Claude Code, Copilot, Cursor, etc.)
> working on this project. Read it fully before writing any code, creating any file, or running
> any command. All architectural decisions are made here — do not deviate without updating this file.

---

## Project overview

A Stripe-inspired payment processing engine built with Java 21 and Spring Boot 3.
It exposes a REST API that handles charges, refunds, idempotency, an immutable event ledger,
and reliable webhook delivery with exponential backoff retries.

**This is a portfolio project** targeting Stripe, JPMorgan, and Amazon internship pipelines.
Code quality, architecture decisions, and test coverage matter as much as features.

---

## Tech stack

| Layer              | Technology                                      |
|--------------------|-------------------------------------------------|
| Language           | Java 21 (use records, sealed classes, pattern matching where appropriate) |
| Framework          | Spring Boot 3.3                                 |
| Database           | PostgreSQL 16 (via Docker locally)              |
| ORM                | Spring Data JPA + Hibernate                     |
| Migration          | Flyway                                          |
| Queueing           | Spring `@Async` + `ScheduledExecutorService` for webhook retries (no Kafka yet) |
| HTTP client        | `RestClient` (Spring 6.1, not RestTemplate)     |
| Auth               | API key header `X-Api-Key` (no OAuth for now)   |
| Testing            | JUnit 5, Mockito, Testcontainers (PostgreSQL)   |
| Build              | Maven (use `./mvnw` wrapper always)             |
| Containerisation   | Docker Compose for local dev only               |
| Docs               | SpringDoc OpenAPI (Swagger UI at `/swagger-ui`) |

---

## Module / package structure

```
com.payments
├── api                     # REST controllers only — no logic here
│   ├── ChargeController
│   ├── RefundController
│   └── WebhookEndpointController
├── domain                  # Core domain models (JPA entities + enums)
│   ├── Charge
│   ├── Refund
│   ├── PaymentEvent
│   ├── WebhookEndpoint
│   ├── WebhookDelivery
│   └── IdempotencyKey
├── dto                     # Request/response DTOs (Java records)
│   ├── request/
│   └── response/
├── service                 # Business logic — one service per domain concept
│   ├── ChargeService
│   ├── RefundService
│   ├── EventLedgerService
│   └── WebhookDeliveryService
├── repository              # Spring Data JPA repositories
├── idempotency             # Idempotency key resolution and locking
│   ├── IdempotencyFilter
│   └── IdempotencyStore
├── webhook                 # Webhook delivery, retry scheduler, signing
│   ├── WebhookDispatcher
│   ├── WebhookSigner
│   └── RetryScheduler
├── exception               # Custom exceptions + global @ControllerAdvice
│   ├── PaymentException
│   ├── IdempotencyConflictException
│   └── GlobalExceptionHandler
└── config                  # Spring config classes
    ├── AsyncConfig
    └── OpenApiConfig
```

**Rules:**
- Controllers MUST NOT contain business logic. They validate input, call a service, return a DTO.
- Services MUST NOT return JPA entities to controllers. Always map to a response DTO.
- Domain entities MUST NOT have public setters — use constructors or builder pattern.
- Never use `@Data` from Lombok on entities. Use `@Getter` only.

---

## Domain concepts (read before touching any entity)

### Charge
A single payment attempt. States: `PENDING → SUCCEEDED | FAILED`.
Once a charge reaches a terminal state (`SUCCEEDED` or `FAILED`) it is immutable.
A charge stores `amountInKobo` (or cents) as a `Long` — never use `Double` or `Float` for money.

### Refund
A reversal of a succeeded charge. A charge can have multiple partial refunds
as long as the total refunded amount does not exceed the original charge amount.
States: `PENDING → SUCCEEDED | FAILED`.

### PaymentEvent (the ledger)
Every state transition on a Charge or Refund appends an immutable record to `payment_events`.
**Nothing is ever updated or deleted in this table.** It is an append-only audit log.
Fields: `id`, `entityType` (CHARGE|REFUND), `entityId`, `eventType`, `payload` (JSONB), `createdAt`.

### IdempotencyKey
Stores the request fingerprint and the saved response for any mutating API call.
If the same idempotency key is received again, the saved response is returned immediately
without re-executing the operation. Keys expire after 24 hours.

### WebhookEndpoint
A URL registered by a "merchant" to receive event notifications.
Stores: `url`, `secret` (for HMAC signing), `enabledEvents` (array), `active`.

### WebhookDelivery
One delivery attempt of one event to one endpoint.
States: `PENDING → DELIVERED | FAILED`.
Stores: `attemptCount`, `nextRetryAt`, `lastResponseCode`, `lastResponseBody`.

---

## API design

All requests must include header `X-Api-Key: test_key` (hardcoded for now).
All responses are JSON. All errors follow this shape:

```json
{
  "error": {
    "code": "card_declined",
    "message": "The card was declined.",
    "param": null
  }
}
```

### Endpoints

```
POST   /v1/charges                          Create a charge
GET    /v1/charges/:id                      Retrieve a charge
POST   /v1/charges/:id/capture              Capture a previously authorised charge
POST   /v1/refunds                          Create a refund
GET    /v1/refunds/:id                      Retrieve a refund
GET    /v1/charges/:id/events               List events for a charge (ledger)
POST   /v1/webhook-endpoints               Register a webhook endpoint
DELETE /v1/webhook-endpoints/:id           Remove a webhook endpoint
```

### Idempotency
All `POST` endpoints accept an optional `Idempotency-Key` header.
If provided and a matching key exists and is completed, return the cached response immediately
with status `200` and header `Idempotency-Replayed: true`.
If the key exists but is still in-flight, return `409 Conflict`.

---

## Database schema (Flyway migrations only — never use `ddl-auto: create`)

Migration naming: `V{n}__{snake_case_description}.sql` in `src/main/resources/db/migration`.

Key constraints:
- `charges.amount_in_kobo` — NOT NULL, CHECK > 0
- `payment_events` — no UPDATE or DELETE ever, enforce via DB trigger in a later migration
- `idempotency_keys.expires_at` — index this column for the cleanup job
- `webhook_deliveries.next_retry_at` — index this for the retry scheduler query

---

## Webhook delivery behaviour

1. On every `charge.succeeded`, `charge.failed`, `refund.succeeded`, `refund.failed` event,
   create a `WebhookDelivery` row per registered endpoint for that event type.
2. `WebhookDispatcher` sends the payload as a `POST` to the endpoint URL.
3. Request includes header `X-Payments-Signature: sha256=<HMAC-SHA256 of body with endpoint secret>`.
4. A `2xx` response marks the delivery `DELIVERED`. Anything else is a failure.
5. Retry schedule (exponential backoff): 10s → 30s → 2m → 10m → 30m → 2h → 8h → 24h (max 8 attempts).
6. `RetryScheduler` runs every 30 seconds via `@Scheduled`, picks up FAILED deliveries where
   `next_retry_at <= now()` and `attempt_count < 8`, and re-dispatches.

---

## Idempotency implementation pattern

```
IncomingRequest (has Idempotency-Key header)
        │
        ▼
IdempotencyFilter intercepts all POST requests
        │
        ├─ No key → pass through normally
        │
        ├─ Key found, status=COMPLETED → return cached response, skip controller
        │
        ├─ Key found, status=IN_FLIGHT → return 409
        │
        └─ Key not found → insert row with status=IN_FLIGHT, pass through
                                │
                                ▼
                        Controller executes
                                │
                                ▼
                        IdempotencyStore.complete(key, response)
                        — sets status=COMPLETED, saves serialised response body
```

Use `SELECT ... FOR UPDATE SKIP LOCKED` to prevent race conditions when two
concurrent requests arrive with the same key.

---

## Error codes (use these consistently)

| Code                    | HTTP Status | Meaning                                      |
|-------------------------|-------------|----------------------------------------------|
| `invalid_request`       | 400         | Missing or malformed parameter               |
| `card_declined`         | 402         | Simulated card decline                       |
| `charge_already_refunded` | 400      | Refund exceeds charge amount                 |
| `charge_not_succeeded`  | 400         | Tried to refund a non-succeeded charge       |
| `idempotency_conflict`  | 409         | Key in-flight or body mismatch               |
| `resource_not_found`    | 404         | Charge/refund not found                      |
| `authentication_error`  | 401         | Missing or invalid API key                   |
| `internal_error`        | 500         | Unexpected server error                      |

---

## Testing rules

- Every service method must have a unit test with mocked dependencies (Mockito).
- Every controller endpoint must have an integration test using `@SpringBootTest` +
  `MockMvc` + Testcontainers PostgreSQL.
- Idempotency and webhook delivery must each have a dedicated integration test class.
- Test class naming: `ChargeServiceTest` (unit), `ChargeControllerIT` (integration).
- Never use `H2` — always use Testcontainers with real PostgreSQL.
- Minimum coverage target: 80% on `service` and `idempotency` packages.

---

## Build & run commands

```bash
# Start local PostgreSQL
docker compose up -d

# Run the app
./mvnw spring-boot:run

# Run all tests (spins up Testcontainers automatically)
./mvnw test

# Build fat JAR
./mvnw package -DskipTests

# Check code style (Checkstyle)
./mvnw checkstyle:check

# View API docs
open http://localhost:8080/swagger-ui/index.html
```

---

## Simulation rules (no real card network)

Since this is a portfolio project with no real payment processor:

- Card number ending in `0000` → always SUCCEEDED
- Card number ending in `1111` → always FAILED (decline)
- Card number ending in `2222` → FAILED with `insufficient_funds`
- All other card numbers → SUCCEEDED

The `ChargeService` applies this logic internally. This is documented in the README
so an interviewer understands the design choice immediately.

---

## What NOT to do

- Do not use `java.util.Date` — use `java.time.Instant` everywhere.
- Do not store money as `Double` or `Float` — always `Long` (smallest currency unit).
- Do not put `@Transactional` on controllers — only on service methods.
- Do not swallow exceptions silently — always log and rethrow or wrap.
- Do not return raw JPA entities from controllers.
- Do not use field injection (`@Autowired` on fields) — constructor injection only.
- Do not commit with the app in a broken test state.

---

## Git conventions

```
feat: add idempotency key resolution
fix: prevent double-refund on concurrent requests
test: add integration tests for webhook retry scheduler
chore: add Flyway migration for webhook_deliveries index
```

Branch naming: `feat/charge-api`, `fix/idempotency-race`, `test/webhook-delivery-it`

### Pull request requirements

Every pull request must have a descriptive conventional title and a complete body.
The body must explain the change for a reviewer who has not watched the implementation:

```markdown
## Summary
What changed and why it matters.

## Implementation
The important classes, endpoints, migrations, or design decisions changed.

## Verification
Exact commands run and their results, including test counts. Mention any checks
that could not run and why.

## Data and operational impact
Schema changes, configuration changes, deployment concerns, or backward-compatibility notes.

## Known limitations and follow-ups
Anything intentionally deferred, including the next phase when relevant.
```

PR descriptions MUST name the source branch and target branch, link or reference the
phase being implemented, call out API or database behavior changes, and state whether
the working tree is clean. Do not use an empty body, a generic phrase such as "update
code", or claim that a check passed when it was not run. When a check is blocked by
the environment, record the exact blocker and the alternative verification performed.

---

## README must cover (write last)

1. What the project is and why it was built
2. Architecture diagram (simple ASCII or Mermaid)
3. How to run locally (Docker Compose + `./mvnw spring-boot:run`)
4. Card simulation rules
5. Example API calls with `curl`
6. Key engineering decisions and tradeoffs (idempotency approach, webhook retry design)

The README is what a recruiter or interviewer reads first. Write it like a technical blog post,
not like boilerplate documentation.


# Phase-by-phase build prompts
# Payment Processing Engine — Java + Spring Boot

Paste each prompt into Claude Code (or your agent of choice) at the start of each phase.
Complete all tasks and tests in a phase before moving to the next.
Each prompt assumes the AGENTS.md is already in the repo root and has been read.

---

## PHASE 1 — Project scaffolding & infrastructure

```
Read AGENTS.md fully before doing anything.

Scaffold a new Spring Boot 3.3 project using the Maven wrapper with the following setup:

Dependencies to add to pom.xml:
- spring-boot-starter-web
- spring-boot-starter-data-jpa
- spring-boot-starter-validation
- spring-boot-starter-actuator
- postgresql (runtime)
- flyway-core
- flyway-database-postgresql
- springdoc-openapi-starter-webmvc-ui
- lombok
- testcontainers (test scope): junit-jupiter, postgresql
- spring-boot-starter-test (test scope)

Create docker-compose.yml at the root that spins up:
- PostgreSQL 16 container on port 5432
- Database name: payments_db, user: payments, password: payments

Create src/main/resources/application.yml with:
- datasource pointing to the docker-compose PostgreSQL
- JPA ddl-auto set to validate (never create)
- Flyway enabled and baseline-on-migrate true
- Logging level INFO for com.payments, DEBUG for org.flywaydb

Create the base package structure under com.payments exactly as defined in AGENTS.md.
Place an empty placeholder class in each package so the structure is committed.

Create the first Flyway migration V1__init_schema.sql with tables:
- charges (id UUID PK, idempotency_key VARCHAR, amount_in_kobo BIGINT NOT NULL CHECK > 0,
  currency VARCHAR(3) NOT NULL DEFAULT 'NGN', card_last_four VARCHAR(4),
  card_number_full VARCHAR(20), description TEXT, status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  failure_code VARCHAR(50), failure_message TEXT, created_at TIMESTAMPTZ, updated_at TIMESTAMPTZ)

- refunds (id UUID PK, charge_id UUID NOT NULL REFERENCES charges(id),
  amount_in_kobo BIGINT NOT NULL CHECK > 0, reason TEXT, status VARCHAR(20) NOT NULL,
  created_at TIMESTAMPTZ, updated_at TIMESTAMPTZ)

- payment_events (id UUID PK, entity_type VARCHAR(20) NOT NULL, entity_id UUID NOT NULL,
  event_type VARCHAR(50) NOT NULL, payload JSONB, created_at TIMESTAMPTZ NOT NULL)

- idempotency_keys (id UUID PK, key VARCHAR(255) NOT NULL UNIQUE, request_path VARCHAR(500),
  request_body_hash VARCHAR(64), status VARCHAR(20) NOT NULL DEFAULT 'IN_FLIGHT',
  response_status INT, response_body TEXT, expires_at TIMESTAMPTZ NOT NULL,
  created_at TIMESTAMPTZ NOT NULL)

- webhook_endpoints (id UUID PK, url VARCHAR(1000) NOT NULL, secret VARCHAR(255) NOT NULL,
  enabled_events TEXT[] NOT NULL, active BOOLEAN NOT NULL DEFAULT true,
  created_at TIMESTAMPTZ, updated_at TIMESTAMPTZ)

- webhook_deliveries (id UUID PK, webhook_endpoint_id UUID NOT NULL REFERENCES webhook_endpoints(id),
  event_type VARCHAR(50) NOT NULL, payload JSONB NOT NULL, status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
  attempt_count INT NOT NULL DEFAULT 0, next_retry_at TIMESTAMPTZ,
  last_response_code INT, last_response_body TEXT,
  created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ)

Add indexes:
- idempotency_keys(expires_at)
- webhook_deliveries(next_retry_at) WHERE status = 'FAILED'
- payment_events(entity_id, entity_type)

Create a V2__seed_test_data.sql with one test webhook_endpoint row pointing to
https://webhook.site/test-placeholder (so there is data to work with immediately).

Run ./mvnw spring-boot:run and confirm the app starts and Flyway runs both migrations cleanly.
Fix any issues before proceeding.
```

---

## PHASE 2 — Domain entities & repositories

```
Read AGENTS.md before writing any code.

Create all JPA entity classes under com.payments.domain:

Charge entity:
- UUID id (@GeneratedValue with UUID strategy)
- Long amountInKobo
- String currency
- String cardLastFour
- String cardNumberFull (not exposed in API responses — internal only)
- String description
- ChargeStatus status (enum: PENDING, SUCCEEDED, FAILED)
- String failureCode
- String failureMessage
- Instant createdAt, updatedAt
- Use @PrePersist and @PreUpdate to set timestamps automatically
- No public setters — use a static factory method Charge.create(...) and explicit state transition methods like charge.markSucceeded() and charge.markFailed(code, message)

ChargeStatus enum: PENDING, SUCCEEDED, FAILED
Add isTerminal() method that returns true for SUCCEEDED and FAILED.

Refund entity:
- UUID id, UUID chargeId, Long amountInKobo, String reason
- RefundStatus status (enum: PENDING, SUCCEEDED, FAILED)
- Instant createdAt, updatedAt
- Same timestamp and no-setter rules as Charge

PaymentEvent entity (append-only — no updatedAt):
- UUID id, String entityType, UUID entityId, String eventType
- String payload (stored as TEXT, we serialize JSON ourselves)
- Instant createdAt
- No update methods at all — only a static factory PaymentEvent.of(...)

IdempotencyKey entity:
- UUID id, String key (unique), String requestPath, String requestBodyHash
- IdempotencyStatus status (enum: IN_FLIGHT, COMPLETED)
- Integer responseStatus, String responseBody
- Instant expiresAt, Instant createdAt

WebhookEndpoint entity:
- UUID id, String url, String secret
- List<String> enabledEvents (mapped as @ElementCollection or array type)
- Boolean active
- Instant createdAt, updatedAt

WebhookDelivery entity:
- UUID id, UUID webhookEndpointId
- String eventType, String payload
- WebhookDeliveryStatus status (enum: PENDING, DELIVERED, FAILED)
- Integer attemptCount, Instant nextRetryAt
- Integer lastResponseCode, String lastResponseBody
- Instant createdAt, updatedAt

Create Spring Data JPA repositories for all five entities.
Add these custom query methods:
- ChargeRepository: Optional<Charge> findByIdempotencyKey(String key)
- IdempotencyKeyRepository: Optional<IdempotencyKey> findByKey(String key);
  void deleteByExpiresAtBefore(Instant now)
- WebhookDeliveryRepository: List<WebhookDelivery> findByStatusAndNextRetryAtBefore(
  WebhookDeliveryStatus status, Instant now)
- WebhookEndpointRepository: List<WebhookEndpoint> findByActiveTrue()

Write unit tests for all entity state transition methods (charge.markSucceeded(), etc.)
using plain JUnit 5 — no Spring context needed.
Run ./mvnw test and confirm all pass.
```

---

## PHASE 3 — DTOs, error handling & API key auth

```
Read AGENTS.md before writing any code. Pay attention to the error response format
and error code table defined there.

Create all DTOs as Java records under com.payments.dto:

Request DTOs:
- CreateChargeRequest(Long amountInKobo, String currency, String cardNumber,
  String description) — add @NotNull and @Min(1) validation annotations
- CreateRefundRequest(UUID chargeId, Long amountInKobo, String reason)
- RegisterWebhookEndpointRequest(String url, List<String> enabledEvents)

Response DTOs:
- ChargeResponse(UUID id, Long amountInKobo, String currency, String cardLastFour,
  String description, String status, String failureCode, String failureMessage,
  Instant createdAt)
- RefundResponse(UUID id, UUID chargeId, Long amountInKobo, String reason,
  String status, Instant createdAt)
- PaymentEventResponse(UUID id, String entityType, UUID entityId, String eventType,
  String payload, Instant createdAt)
- WebhookEndpointResponse(UUID id, String url, List<String> enabledEvents,
  Boolean active, Instant createdAt)
- ErrorResponse record with a nested Error record: ErrorResponse(Error error)
  where Error(String code, String message, String param)

Create custom exceptions under com.payments.exception:
- PaymentException(String code, String message, int httpStatus)
- ResourceNotFoundException extends PaymentException (always 404)
- IdempotencyConflictException extends PaymentException (always 409)
- InvalidRequestException extends PaymentException (always 400)
- AuthenticationException extends PaymentException (always 401)

Create GlobalExceptionHandler annotated @RestControllerAdvice:
- Handle PaymentException → return ErrorResponse with the exception's code/message and httpStatus
- Handle MethodArgumentNotValidException → return 400 with code=invalid_request,
  message lists the first validation error, param is the field name
- Handle all other Throwable → log the stack trace, return 500 with code=internal_error

Create ApiKeyAuthFilter implements OncePerRequestFilter:
- Read header X-Api-Key
- If missing or not equal to "test_key" (from application.yml, not hardcoded in code),
  write a 401 ErrorResponse and return immediately
- Exclude /swagger-ui/**, /v3/api-docs/**, /actuator/health from auth

Add api.key=test_key to application.yml.

Write unit tests for GlobalExceptionHandler using MockMvc standaloneSetup.
Run ./mvnw test and confirm all pass.
```

---

## PHASE 4 — Charge API & card simulation

```
Read AGENTS.md before writing any code. Pay close attention to the card simulation
rules and the ChargeService rules.

Create ChargeService under com.payments.service:

implement createCharge(CreateChargeRequest request, String idempotencyKey):
- Generate a UUID for the charge
- Determine outcome using card simulation logic from AGENTS.md
  (last 4 digits of cardNumber: 0000→SUCCEEDED, 1111→FAILED/card_declined,
  2222→FAILED/insufficient_funds, anything else→SUCCEEDED)
- Create the Charge entity via Charge.create(...)
- Set status immediately to SUCCEEDED or FAILED based on simulation
- Save to repository
- Emit a PaymentEvent via EventLedgerService for charge.created and then
  charge.succeeded or charge.failed
- Return ChargeResponse mapped from the saved entity

implement getCharge(UUID id):
- Find by id, throw ResourceNotFoundException if absent
- Return ChargeResponse

Create EventLedgerService:
- appendEvent(String entityType, UUID entityId, String eventType, Object payload)
- Serialize payload to JSON string using Jackson ObjectMapper
- Save PaymentEvent via repository

Create ChargeController under com.payments.api:
- POST /v1/charges → calls chargeService.createCharge
  Read Idempotency-Key header (optional) and pass to service
- GET /v1/charges/{id} → calls chargeService.getCharge
- GET /v1/charges/{id}/events → calls eventLedgerService.getEventsForEntity(id, "CHARGE")
  Add getEventsForEntity to EventLedgerService

Add @Operation and @ApiResponse annotations for SpringDoc on all endpoints.

Write integration tests ChargeControllerIT using @SpringBootTest(webEnvironment=RANDOM_PORT)
+ Testcontainers PostgreSQL + TestRestTemplate or MockMvc:
- Test: POST /v1/charges with card 4242424200000000 → 200, status=SUCCEEDED
- Test: POST /v1/charges with card 4242424211110000 → 200, status=FAILED, failureCode=card_declined
- Test: POST /v1/charges with card 4242424222220000 → 200, status=FAILED, failureCode=insufficient_funds
- Test: GET /v1/charges/{id} with valid id → 200
- Test: GET /v1/charges/{id} with unknown id → 404
- Test: POST without X-Api-Key → 401
- Test: GET /v1/charges/{id}/events → 200, list contains charge.created and charge.succeeded

Run ./mvnw test. All must pass before proceeding.
```

---

## PHASE 5 — Refund API

```
Read AGENTS.md before writing any code.

Create RefundService under com.payments.service:

implement createRefund(CreateRefundRequest request):
- Fetch the charge by chargeId, throw ResourceNotFoundException if absent
- If charge.status != SUCCEEDED throw InvalidRequestException with code=charge_not_succeeded
- Sum all existing refund amountInKobo for this chargeId from RefundRepository
- If existingRefunds + request.amountInKobo > charge.amountInKobo
  throw InvalidRequestException with code=charge_already_refunded,
  message="Refund amount exceeds the charge amount"
- Create Refund entity with status SUCCEEDED (simulate instant success)
- Save to repository
- Append payment events: refund.created and refund.succeeded via EventLedgerService
- Return RefundResponse

implement getRefund(UUID id):
- Find by id, throw ResourceNotFoundException if absent
- Return RefundResponse

Add a convenience query to RefundRepository:
  Long sumAmountByChargeId(UUID chargeId)
  using @Query("SELECT COALESCE(SUM(r.amountInKobo), 0) FROM Refund r WHERE r.chargeId = :chargeId")

Create RefundController under com.payments.api:
- POST /v1/refunds → createRefund
- GET /v1/refunds/{id} → getRefund

Write integration tests RefundControllerIT:
- Test: full refund of a succeeded charge → 200
- Test: partial refund (half amount) → 200
- Test: two partial refunds that together equal the charge → both 200
- Test: refund that exceeds charge amount → 400, code=charge_already_refunded
- Test: refund of a FAILED charge → 400, code=charge_not_succeeded
- Test: refund of non-existent charge → 404

Run ./mvnw test. All must pass before proceeding.
```

---

## PHASE 6 — Idempotency

```
Read AGENTS.md before writing any code. The idempotency flow is described
precisely in the "Idempotency implementation pattern" section — implement it exactly.

Create IdempotencyStore under com.payments.idempotency:

implement Optional<IdempotencyKey> findActiveKey(String key):
- Look up the key in the repository
- Return empty if not found or if expires_at has passed

implement IdempotencyKey startRequest(String key, String requestPath, String requestBodyHash):
- Use @Transactional with SELECT FOR UPDATE to prevent race conditions
- If key already exists and is IN_FLIGHT → throw IdempotencyConflictException
- If key already exists and is COMPLETED → return it (caller will short-circuit)
- If not found → insert new row with status=IN_FLIGHT, expiresAt = now + 24 hours

implement void completeRequest(String key, int responseStatus, String responseBody):
- Update the key row: status=COMPLETED, responseStatus, responseBody

Create IdempotencyFilter implements OncePerRequestFilter:
- Only intercept POST requests
- If no Idempotency-Key header → pass through (chain.doFilter)
- Hash the request body using SHA-256 (cache the body bytes using ContentCachingRequestWrapper)
- Call idempotencyStore.findActiveKey:
    - If COMPLETED → write the cached responseBody to the HttpServletResponse,
      set status to cached responseStatus,
      add header Idempotency-Replayed: true, return (do not call chain.doFilter)
    - If IN_FLIGHT → write 409 ErrorResponse, return
    - If not found → start the request (IN_FLIGHT), wrap the response in
      ContentCachingResponseWrapper, call chain.doFilter, then complete the key
      with the actual response status and body

Register IdempotencyFilter as a @Bean with FilterRegistrationBean, order after ApiKeyAuthFilter.

Add a @Scheduled cleanup job in IdempotencyStore that runs every hour and calls
deleteByExpiresAtBefore(Instant.now()).
Enable scheduling in AsyncConfig with @EnableScheduling.

Write integration tests IdempotencyIT:
- Test: POST /v1/charges twice with same Idempotency-Key → second returns same response,
  header Idempotency-Replayed: true, and only ONE charge row exists in DB
- Test: POST /v1/charges with same key but different body → 409
- Test: two concurrent requests with same key → one succeeds, one gets 409
  (simulate with two threads using ExecutorService)
- Test: POST /v1/charges without Idempotency-Key header → normal processing, no replayed header

Run ./mvnw test. All must pass before proceeding.
```

---

## PHASE 7 — Webhook delivery & retry

```
Read AGENTS.md before writing any code. The webhook delivery behaviour section
defines retry schedule and HMAC signing exactly — implement it as specified.

Create WebhookSigner under com.payments.webhook:
- String sign(String payload, String secret)
- Use HmacSHA256, return "sha256=" + hex(hmac)

Create WebhookDispatcher under com.payments.webhook:
- Inject RestClient and WebhookDeliveryRepository
- void dispatch(WebhookDelivery delivery, WebhookEndpoint endpoint):
    - Serialize delivery.payload
    - Sign with WebhookSigner
    - POST to endpoint.url with headers:
        Content-Type: application/json
        X-Payments-Signature: <signed>
        X-Payments-Event: <eventType>
    - On 2xx: update delivery status=DELIVERED, attemptCount++
    - On non-2xx or exception: update delivery status=FAILED, attemptCount++,
      set nextRetryAt using exponential backoff from AGENTS.md schedule
      (10s, 30s, 2m, 10m, 30m, 2h, 8h, 24h based on attemptCount)
    - If attemptCount >= 8: set status=FAILED permanently (no more retries)
    - Save delivery, append payment_event webhook.delivered or webhook.failed

Update EventLedgerService to trigger webhook delivery after appending an event:
- After appending charge.succeeded, charge.failed, refund.succeeded, refund.failed:
  - Load all active WebhookEndpoints from repository
  - Filter by endpoints where enabledEvents contains the eventType or "*"
  - For each matching endpoint, create a WebhookDelivery row with status=PENDING
  - Call webhookDispatcher.dispatch asynchronously using @Async

Create RetryScheduler under com.payments.webhook:
- @Scheduled(fixedDelay = 30000) void retryFailedDeliveries()
- Query: find all WebhookDelivery where status=FAILED and nextRetryAt <= now()
- For each, load the WebhookEndpoint, call webhookDispatcher.dispatch
- Log each retry attempt at INFO level with delivery id and attempt count

Configure @Async in AsyncConfig with a named executor "webhookExecutor":
- corePoolSize=4, maxPoolSize=8, queueCapacity=500

Create WebhookEndpointController:
- POST /v1/webhook-endpoints → register endpoint, return WebhookEndpointResponse
- DELETE /v1/webhook-endpoints/{id} → set active=false (soft delete)

Write integration tests WebhookDeliveryIT using a MockWebServer (OkHttp MockWebServer
dependency in test scope) to capture outgoing webhook requests:
- Test: charge.succeeded event triggers delivery to registered endpoint —
  assert MockWebServer received a POST with correct signature header
- Test: delivery to a failing endpoint (MockWebServer returns 500) →
  delivery status=FAILED, nextRetryAt is set correctly for attempt 1 (10s from now)
- Test: RetryScheduler picks up a FAILED delivery with nextRetryAt in the past
  and retries it successfully
- Test: delivery after 8 failed attempts → status=FAILED, no new nextRetryAt

Run ./mvnw test. All must pass before proceeding.
```

---

## PHASE 8 — Polish, README & final checks

```
Read AGENTS.md. This is the final phase — no new features, only quality.

1. Run ./mvnw test and confirm 100% of tests pass. Fix any flaky tests.

2. Run ./mvnw checkstyle:check. Fix all violations.

3. Check test coverage:
   - Add jacoco-maven-plugin to pom.xml
   - Run ./mvnw test jacoco:report
   - Open target/site/jacoco/index.html
   - Confirm service and idempotency packages are at or above 80% line coverage
   - Add tests to close any gaps

4. Review all API error responses manually:
   - POST /v1/charges with missing amountInKobo → 400, code=invalid_request
   - GET /v1/charges/not-a-uuid → 400 (Spring handles this)
   - Any endpoint with wrong API key → 401

5. Add @Schema annotations to all DTO records for clean Swagger documentation.
   Open http://localhost:8080/swagger-ui/index.html and confirm every endpoint
   is documented with request/response examples.

6. Write README.md covering all sections listed in AGENTS.md:
   a. What the project is (2-3 sentences, lead with what it demonstrates)
   b. Architecture: ASCII diagram showing Request → Filter (Auth + Idempotency)
      → Controller → Service → DB, and async path → WebhookDispatcher → External URL
   c. How to run locally (exact commands, no assumptions)
   d. Card simulation table (card suffix, outcome, error code)
   e. Idempotency behaviour explanation (1 short paragraph, then a sequence diagram if you can)
   f. Webhook delivery and retry schedule (table format)
   g. Example curl commands for: create charge, create refund, register webhook,
      duplicate request with idempotency key
   h. Engineering decisions section: why append-only ledger, why idempotency via DB
      rather than Redis (simplicity tradeoff), why exponential backoff

7. Final git hygiene:
   - Ensure no secrets, no real card numbers, no .env files are committed
   - Confirm .gitignore covers target/, *.env, application-local.yml
   - Write a clean, conventional commit for each phase if not already done

8. Optional stretch goals to add if time allows (document in README as "planned"):
   - Stripe-style pagination (limit + starting_after cursor) on GET /v1/charges
   - A simple dashboard HTML page at /dashboard showing charge stats
   - Multi-currency conversion using a hardcoded rate table
   - Webhook signature verification test endpoint: POST /v1/webhook-endpoints/test
```

---

## Quick reference: what each phase proves to a recruiter

| Phase | What it signals                                               |
|-------|---------------------------------------------------------------|
| 1     | You know how to set up a production-grade Spring Boot project |
| 2     | You understand JPA, domain modelling, and immutability        |
| 3     | You think in terms of API contracts and error handling        |
| 4     | You can implement business logic cleanly with simulation      |
| 5     | You handle edge cases and financial constraints correctly      |
| 6     | You understand distributed systems and race conditions        |
| 7     | You can build async, reliable background systems              |
| 8     | You care about quality, docs, and handoff — senior trait      |
