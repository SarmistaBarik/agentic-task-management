# Task Management System – Technical Design

| Item | Value |
|---|---|
| Document type | Technical Design (architecture) |
| Status | DRAFT – for Engineering Manager approval |
| Version | 0.2 |
| Date | 2026-12-18 (revised 2026-12-19) |
| Author | Principal Engineer |
| Source of truth | `docs/requirements.md` v1.0 (APPROVED). This design does not change any business requirement. |
| Companion documents | `docs/api-specification.md`, `docs/database-design.md`, `docs/testing-strategy.md` |
| Revision 0.2 | Code-review fixes M-1 (blank-title check) and M-4 (delete race). See Section 15, Change Log. |

> No Java implementation code is included. Package trees, schema tables, JSON examples and short configuration notes only.

---

## 1. Goals and Constraints

| Goal | How the design meets it |
|---|---|
| Satisfy FR-01–FR-24 and BR-01–BR-24 exactly | Rules live in one place (the service and the `Task` entity) and are traced in Section 14. |
| Simple, conventional Spring Boot application | Single deployable, three layers, no messaging, no caching, no microservices. |
| Testable | Business logic is free of HTTP and SQL concerns; time comes from an injected `Clock`; current user comes from an injectable provider. |
| Easy to change the open assumptions (Section 13) | Each assumption is isolated in one component or one configuration property. |

### 1.1 Technology stack

| Technology | Use | Justification |
|---|---|---|
| Java 17 | Language | Mandated. Records for DTOs; enums for priority/status. |
| Spring Boot 3 (Web MVC) | REST API | Mandated. Blocking MVC is sufficient for the expected load. |
| Spring Data JPA (Hibernate 6) | Persistence | Mandated. `@Version` gives optimistic locking (BR-15); Specifications give composable filters (BR-18). |
| H2 Database | Dev and test database | Mandated. See trade-off T-01 for production. |
| Maven | Build | Mandated. |
| JUnit 5, Mockito | Testing | Mandated. Delivered through `spring-boot-starter-test`. |
| **Added:** `spring-boot-starter-validation` (Bean Validation) | Declarative input validation | Needed for BR-03, BR-04, BR-22, AC-01.4–01.6 with consistent field-level messages (NFR-03). |
| **Added:** `spring-boot-starter-security` | Sign-in and per-request authentication | Needed for FR-22, BR-20, AC-10.3. Provides password hashing (BCrypt) and standard 401 handling. |
| **Added:** `spring-security-test` (test scope) | Authenticated MVC tests | Needed to test AC-10.x without real credentials. |
| **Added:** Flyway (`flyway-core`) | Versioned schema migrations | Same scripts run on H2 now and on a production database later (T-01); lets JPA run with `ddl-auto=validate` so the schema is reviewed, not generated. |
| **Added:** `spring-boot-starter-actuator` (health endpoint only) | Liveness/readiness probe | Supports monitoring for the 99.5% availability target (NFR-05). Only `/actuator/health` is exposed. |

Deliberately **not** added: Lombok (records cover DTOs), MapStruct (one hand-written mapper is enough), caching, JWT libraries, OpenAPI generator (can be added later without design change).

---

## 2. Architecture Overview

### 2.1 Context

```
+-------------------+        HTTPS / JSON         +------------------------------+        JDBC        +-----------+
|  Client (separate)| --------------------------> |  Task Management API         | -----------------> | Database  |
|  web/mobile app   |  HTTP Basic credentials     |  (Spring Boot, stateless)    |                    | H2 (dev)  |
|  – out of scope   | <-------------------------- |                              |                    | RDBMS(prod)|
+-------------------+   JSON / problem+json       +------------------------------+                    +-----------+
```

The system is a **REST API consumed by a separate client** (assumption A-02). The client owns all screens, confirmation dialogs, "no matching tasks" messages, refresh behaviour and WCAG compliance; the API provides the data, the rules and plain-language error messages that a client can show directly.

### 2.2 Layers

```
            ┌───────────────────────────────────────────────────────────┐
 HTTP  ───► │ Security filter chain (authentication, 401)               │
            ├───────────────────────────────────────────────────────────┤
            │ Web layer:   TaskController, UserController               │
            │              DTO records + Bean Validation, TaskMapper    │
            │              GlobalExceptionHandler (problem+json)        │
            ├───────────────────────────────────────────────────────────┤
            │ Service layer: TaskService  (transactions, ownership,     │
            │              normalisation, idempotency, no-change rule,  │
            │              version check)                               │
            │ Domain:      Task entity (status/completion behaviour),   │
            │              TaskStatus, TaskPriority                     │
            ├───────────────────────────────────────────────────────────┤
            │ Persistence: TaskRepository, TaskSpecifications,          │
            │              UserAccountRepository (Spring Data JPA)      │
            └───────────────────────────────────────────────────────────┘
```

Dependency direction is strictly downward. The web layer never touches repositories; the service layer never sees HTTP types; entities never leave the service layer (controllers receive DTOs).

### 2.3 Component responsibilities

| Component | Layer | Responsibilities | Must not |
|---|---|---|---|
| `SecurityConfig` | config | Stateless HTTP Basic authentication, BCrypt password encoder, which paths need sign-in, JSON 401 entry point, CORS allow-list property. | Contain business rules. |
| `DatabaseUserDetailsService` | user/security | Loads a `UserAccount` by username for Spring Security; exposes the user's id in the principal. | Know about tasks. |
| `CurrentUserProvider` | user/security | Returns the authenticated user's id from the security context. Single place the service gets "who is calling". | Be bypassed – the service never accepts an owner id from the request. |
| `TaskController` | task/api | Map HTTP to service calls; trigger Bean Validation; read the `Idempotency-Key` header; set status codes and `Location`; convert results via `TaskMapper`. | Contain business logic or catch exceptions. |
| `UserController` | user/api | `GET /api/v1/users/me` – lets the client confirm a sign-in. | — |
| DTO records | task/api/dto | Shape of requests and responses; carry validation annotations. | Be persisted. |
| `TaskMapper` | task/api | Entity → `TaskResponse`; page of entities → `TaskPageResponse`. | Apply rules. |
| `TaskService` | task/service | All task use cases: create, get, list/search/filter, update, delete. Owns transactions, ownership scoping, input normalisation (trim title, blank description → null, blank search → none), idempotent create, version check, no-change detection, timestamps via `Clock`. | Depend on web types. |
| `Task` (entity) | task/domain | Holds task state; enforces invariants that belong to the task itself: always one priority and one status, `completedAt` set/cleared on status changes (BR-13), apply-edit operation that reports whether anything changed. | Read the clock itself (time is passed in). |
| `TaskStatus`, `TaskPriority` | task/domain | Closed enums: the single source of allowed values (BR-01, BR-02). | — |
| `TaskRepository` | task/repository | Spring Data JPA repository with Specification support; owner-scoped finders (`findByIdAndOwnerId`, `findByOwnerIdAndIdempotencyKey`). | Be called with an unscoped id from the web layer. |
| `TaskSpecifications` | task/repository | Small, composable predicates: owned-by, text-contains (escaped, case-insensitive), status-in, priority-in. | Build SQL strings. |
| `GlobalExceptionHandler` | common/error | Translate every exception into an RFC 7807 `application/problem+json` response with a stable `code` and plain-language `detail`. | Leak stack traces, SQL or another user's data. |
| `NotBlankText` constraint + validator | common/validation | Required text with at least one non-whitespace character, using `String.isBlank()` – the same whitespace definition as the `strip()` applied before saving, so Unicode spaces (e.g. U+2003, U+3000) count as blank (BR-03). Replaces `@NotBlank`, whose check uses `trim()` and only removes characters up to U+0020. | — |
| `MaxCodePoints` constraint + validator | common/validation | Length checks counted in user-perceived characters (Unicode code points), optionally after trimming (A-06). | — |
| `ClockConfig` | config | Provides a UTC `Clock` bean (fixed clock in tests). | — |

### 2.4 Request flow – update a task (most complex path)

1. Security filter authenticates HTTP Basic credentials → 401 problem if missing/invalid (AC-10.3).
2. `TaskController` deserialises `UpdateTaskRequest`; Bean Validation runs → 400 `VALIDATION_FAILED` with field errors (AC-02.2, AC-01.5, AC-01.6).
3. `TaskService.update(id, request)` (one transaction):
   1. `ownerId = CurrentUserProvider.currentUserId()`.
   2. `TaskRepository.findByIdAndOwnerId(id, ownerId)` → absent ⇒ `TaskNotFoundException` (404) – covers both "deleted elsewhere" (AC-02.4) and "belongs to another user" (AC-10.2).
   3. Compare `request.version` with the entity's version → different ⇒ `TaskVersionConflictException` (409) carrying the current task (AC-02.5, BR-15).
   4. Normalise input (trim title; blank description → null).
   5. Ask the entity to apply the edit. If nothing differs ⇒ return the task unchanged: no save, no version bump, `updatedAt` unchanged (AC-02.7, BR-12, EC-08, EC-12).
   6. Otherwise the entity updates fields, handles `completedAt` for status transitions (BR-13), and `updatedAt = now(clock)`.
4. On commit Hibernate issues `UPDATE … WHERE id=? AND version=?`. Zero rows (a concurrent change slipped in between steps 2 and commit) ⇒ `OptimisticLockingFailureException`. The service re-checks existence: row gone ⇒ 404, row present ⇒ 409.
5. Controller maps the entity to `TaskResponse` → 200.

### 2.5 Request flow – create a task

1. Authenticate; validate body and require the `Idempotency-Key` header (400 if missing/invalid).
2. `TaskService.create(request, idempotencyKey)`:
   1. Look up `findByOwnerIdAndIdempotencyKey`. Found ⇒ return it flagged as a replay (BR-21, AC-01.9).
   2. Otherwise apply defaults (priority MEDIUM – BR-07; status TODO – BR-08), trim title, set `createdAt = updatedAt = now`, set `completedAt = now` if status is COMPLETED (BR-09, BR-13), save.
   3. If the insert violates the unique `(owner_id, idempotency_key)` constraint (two identical requests racing), re-read and return the existing task as a replay.
3. Controller returns **201** + `Location` for a new task, **200** + `Idempotent-Replayed: true` for a replay. Body is identical in both cases.

### 2.6 Request flow – list / search / filter

1. Authenticate; bind query parameters into a `TaskSearchCriteria` record (`q`, `status[]`, `priority[]`, `page`, `size`); validate (`q` ≤ 200 characters after trim – BR-22; enums valid; page/size bounds).
2. `TaskService.search(criteria)` (read-only transaction) composes Specifications: always `ownedBy(currentUser)`; `textContains(q)` only if `q` is not blank (BR-17); `statusIn(...)`/`priorityIn(...)` only if values are given (BR-18). Sort is fixed: `createdAt DESC, id DESC` (BR-19, A-11).
3. Repository returns a page; controller maps it to `TaskPageResponse` (empty `content` when nothing matches – the client shows the FR-20 message).

### 2.7 Request flow – delete a task

1. Authenticate.
2. `TaskService.delete(id)` (programmatic write transaction):
   1. `TaskRepository.findByIdAndOwnerId(id, ownerId)` → absent ⇒ `TaskNotFoundException` (404) – already deleted or someone else's (AC-03.4, AC-10.2).
   2. Delete the loaded task and **flush inside the transaction**. Hibernate issues `DELETE … WHERE id=? AND version=?`, so a concurrent change surfaces here as `OptimisticLockingFailureException` rather than at commit.
3. On `OptimisticLockingFailureException`, re-read in a fresh read-only transaction (as update does, §2.4 step 4):
   - row gone (deleted elsewhere) ⇒ `TaskNotFoundException` → **404** (AC-03.4);
   - row present (changed elsewhere since it was loaded) ⇒ `TaskVersionConflictException` with the latest task → **409** (BR-15).
4. Controller returns **204**.

---

## 3. Package Structure

Base package `com.taskmanagement` (assumption – rename freely). Package-by-feature at the top, layers inside each feature.

```
com.taskmanagement
├── TaskManagementApplication
├── config
│   ├── SecurityConfig            // filter chain, BCrypt, 401 entry point, CORS
│   └── ClockConfig               // UTC Clock bean
├── common
│   ├── error
│   │   ├── GlobalExceptionHandler
│   │   ├── ErrorCode             // enum of stable error codes
│   │   ├── TaskNotFoundException
│   │   ├── TaskVersionConflictException
│   │   └── ProblemDetailFactory  // builds problem+json bodies consistently
│   └── validation
│       ├── MaxCodePoints         // constraint annotation
│       └── MaxCodePointsValidator
├── task
│   ├── api
│   │   ├── TaskController
│   │   ├── TaskMapper
│   │   └── dto
│   │       ├── CreateTaskRequest
│   │       ├── UpdateTaskRequest
│   │       ├── TaskSearchCriteria
│   │       ├── TaskResponse
│   │       └── TaskPageResponse
│   ├── domain
│   │   ├── Task                  // JPA entity
│   │   ├── TaskPriority          // LOW, MEDIUM, HIGH
│   │   └── TaskStatus            // TODO, IN_PROGRESS, COMPLETED
│   ├── service
│   │   ├── TaskService
│   │   └── CreateResult          // task + "replayed" flag
│   └── repository
│       ├── TaskRepository
│       └── TaskSpecifications
└── user
    ├── api
    │   ├── UserController        // GET /api/v1/users/me
    │   └── dto/CurrentUserResponse
    ├── domain
    │   └── UserAccount           // JPA entity
    ├── repository
    │   └── UserAccountRepository
    └── security
        ├── DatabaseUserDetailsService
        ├── AuthenticatedUser     // principal carrying user id + username
        └── CurrentUserProvider

src/main/resources
├── application.yml               // common settings
├── application-dev.yml           // H2 file DB, H2 console, dev seed users
├── application-prod.yml          // external DB placeholders, console off
└── db
    ├── migration                 // V1__create_user_account.sql, V2__create_task.sql, V3__task_title_not_empty.sql
    └── dev-data                  // R__seed_dev_users.sql (dev profile only)
```

---

## 4. Service and Repository Responsibilities

### 4.1 `TaskService` operations

| Operation | Input | Output | Rules applied | Errors |
|---|---|---|---|---|
| `create` | `CreateTaskRequest`, idempotency key | `CreateResult` (task, replayed flag) | FR-01–FR-06, BR-03–BR-09, BR-13, BR-21 | — (validation errors raised before the service) |
| `get` | task id | `Task` | FR-08, BR-20 | `TaskNotFoundException` |
| `search` | `TaskSearchCriteria` | `Page<Task>` | FR-07, FR-14–FR-19, FR-23, BR-16–BR-19, BR-23 | — |
| `update` | task id, `UpdateTaskRequest` | `Task` | FR-09–FR-11, BR-03–BR-05, BR-10–BR-13, BR-15 | `TaskNotFoundException`, `TaskVersionConflictException` |
| `delete` | task id | — | FR-12, BR-14, BR-15, BR-20 | `TaskNotFoundException`, `TaskVersionConflictException` (concurrent change, §2.7) |

Transactions: `create`, `update` and `delete` use programmatic transactions (`TransactionTemplate`), because their recovery read after a failed flush must run in a fresh transaction – an annotated outer transaction would already be marked rollback-only. These three methods must **not** be annotated with `@Transactional`. `get` and `search` are `@Transactional(readOnly = true)`. Every operation obtains the owner from `CurrentUserProvider`; no method accepts an owner id from the caller.

`TaskService` is a concrete class (no interface) – there is one implementation and Mockito can mock classes. An interface can be extracted later without affecting callers (see T-07).

### 4.2 `Task` entity behaviour (described, not coded)

- **Create factory**: takes title, description, priority, status, owner id, idempotency key and `now`; sets `createdAt = updatedAt = now`, and `completedAt = now` when status is COMPLETED.
- **Apply edit**: takes the four editable values and `now`; returns whether anything changed. If changed: updates values; on a transition *into* COMPLETED sets `completedAt = now`; on a transition *out of* COMPLETED clears it; when status is unchanged leaves `completedAt` untouched (A-08); sets `updatedAt = now`.
- **Title guard**: create and apply-edit refuse a null or blank title (`String.isBlank()`) with `IllegalArgumentException`, so no code path can store a blank title (BR-03). Normally unreachable: request validation rejects blank titles first.
- No setters for `id`, `ownerId`, `createdAt`, `updatedAt`, `completedAt`, `version` – they cannot be changed by API input (BR-12).

### 4.3 `TaskRepository`

| Method (by intent) | Purpose |
|---|---|
| `findByIdAndOwnerId` | Owner-scoped single read for get/update/delete (BR-20). |
| `findByOwnerIdAndIdempotencyKey` | Idempotent create lookup (BR-21). |
| `findAll(Specification, Pageable)` | Search/filter/list (inherited from `JpaSpecificationExecutor`). |
| `save`, `delete` | Inherited. |

`TaskSpecifications`: `ownedBy(ownerId)`, `textContains(phrase)`, `statusIn(set)`, `priorityIn(set)`. Each returns "no restriction" when its input is empty, so the service just combines all four with AND (BR-18).

### 4.4 `UserAccountRepository`

`findByUsername` only. Accounts are provisioned outside the API in this release (A-01).

---

## 5. Validation Strategy

Validation happens in three places, each with one job:

| Where | What | Examples |
|---|---|---|
| **Bean Validation on DTOs** (web layer) | Shape and format of input; runs before the service. | Title `@NotBlankText` (rejects empty and whitespace-only, including Unicode spaces – BR-03, AC-01.4); title `@MaxCodePoints(200, trimmed)`; description `@MaxCodePoints(5000)` (BR-04); `version` `@NotNull` on update; `q` `@MaxCodePoints(200, trimmed)` (BR-22); `page ≥ 0`, `1 ≤ size ≤ 100`. |
| **Deserialisation** (Jackson) | Enum values and JSON syntax. | `"priority": "URGENT"` → 400 listing `LOW, MEDIUM, HIGH` (AC-01.6, EC-07). Same for `status` query parameters. |
| **Service / entity** | Business rules that depend on stored state, and entity invariants. | Ownership, version match, no-change detection, completion timestamps, idempotency; entity refuses a blank title. |
| **Database constraints** | Last line of defence (NFR-06). | NOT NULL, CHECK on enum values, CHECK on status/`completedAt` consistency, CHECK that `title` is not empty (V3), unique idempotency key. |

Rules of thumb:

- **Trimming**: title trimmed before length check and before saving (BR-05). Description is *not* trimmed, but a description that is empty or only whitespace is stored as `null` (A-06). Search text is trimmed; blank means "no search" (BR-17).
- **Character counting**: limits are counted in Unicode code points, so an emoji counts as one character (A-06). This is why a custom `@MaxCodePoints` constraint is used instead of `@Size` (which counts UTF-16 units).
- **Any characters allowed** (BR-04, EC-03): no character whitelist. Line breaks in the title are accepted (A-06).
- **No HTML sanitising** (EC-04): text is stored exactly as entered (NFR-06) and returned as JSON string values. Rendering as plain text is the client's job; the API sets `Content-Type: application/json` and `X-Content-Type-Options: nosniff` (Spring Security default).
- **Read-only fields in requests** (`id`, `createdAt`, `updatedAt`, `completedAt`) are not part of the request DTOs and are ignored if sent (BR-12).
- **Messages** are plain language and say how to fix the problem (NFR-03), e.g. "Title must be 200 characters or fewer." Messages are kept in `ValidationMessages.properties` so wording can be changed without code changes.

---

## 6. Exception Handling and Error Response Model

All errors use **RFC 7807 Problem Details** (`application/problem+json`), built with Spring 6's `ProblemDetail`, plus two extension members: a stable machine-readable `code` and, for validation errors, an `errors` array.

```json
{
  "type": "https://taskmanagement.example/problems/validation-failed",
  "title": "Validation failed",
  "status": 400,
  "detail": "One or more fields are invalid. Correct them and try again.",
  "instance": "/api/v1/tasks",
  "code": "VALIDATION_FAILED",
  "errors": [
    { "field": "title", "message": "Title is required." }
  ]
}
```

| Exception (source) | HTTP | `code` | Notes |
|---|---|---|---|
| `MethodArgumentNotValidException`, `HandlerMethodValidationException`, `ConstraintViolationException` | 400 | `VALIDATION_FAILED` | Field-level `errors`. |
| `HttpMessageNotReadableException` caused by an unknown enum value | 400 | `VALIDATION_FAILED` | Message lists the allowed values (AC-01.6). |
| `HttpMessageNotReadableException` (malformed JSON), `MethodArgumentTypeMismatchException` (e.g. non-numeric id) | 400 | `MALFORMED_REQUEST` | |
| `MissingRequestHeaderException` (`Idempotency-Key`) | 400 | `VALIDATION_FAILED` | Field `Idempotency-Key`. |
| Authentication failure (security entry point) | 401 | `UNAUTHENTICATED` | Includes `WWW-Authenticate: Basic`. No task data (AC-10.3). |
| `TaskNotFoundException` | 404 | `TASK_NOT_FOUND` | Same response for "never existed", "deleted" and "someone else's" (AC-02.4, AC-03.4, AC-10.2, A-12). |
| `TaskVersionConflictException`, unresolved `OptimisticLockingFailureException` | 409 | `TASK_VERSION_CONFLICT` | `TaskVersionConflictException` (from update or delete) includes `currentTask` (the latest saved version) so the client can show it and let the user re-apply (BR-15, A-03). An unresolved `OptimisticLockingFailureException` is a safety net only; the service now resolves every known race to 404 or 409 itself. |
| `HttpRequestMethodNotSupportedException` | 405 | `METHOD_NOT_ALLOWED` | |
| `HttpMediaTypeNotSupportedException` | 415 | `UNSUPPORTED_MEDIA_TYPE` | |
| Any other exception | 500 | `INTERNAL_ERROR` | Generic message; full details logged server-side with a correlation id returned in the body. |

Domain exceptions are unchecked, carry no HTTP knowledge, and are thrown only by the service. The controller never catches exceptions.

---

## 7. Security and Authentication

| Aspect | Decision |
|---|---|
| Mechanism | **HTTP Basic over HTTPS, stateless** (no server session). Every request carries credentials. Simplest option that meets FR-22; no token issuing, refresh or revocation logic. |
| Password storage | BCrypt via Spring Security's `DelegatingPasswordEncoder`. |
| Accounts | Stored in `user_account`. Provisioned outside the API (dev seed migration; ops script in other environments). No registration, password reset or account removal endpoints (A-01, EC-30). |
| Sign-in / sign-out | Client verifies credentials with `GET /api/v1/users/me`. Sign-out = client discards credentials. No server-side session timeout exists (A-01). |
| Authorisation | Every `/api/**` endpoint requires authentication. Ownership is enforced in the **query** (`… WHERE owner_id = :currentUser`), never by post-filtering, so other users' tasks are never loaded (BR-20, AC-10.1). |
| Not-found vs forbidden | Always 404 for tasks the caller does not own (A-12, AC-10.2). |
| CSRF | Disabled: the API uses no cookies or sessions, so CSRF does not apply. Must be revisited if cookie-based sessions are introduced (T-03). |
| CORS | Allowed origins come from a property (`app.cors.allowed-origins`), empty by default (A-02). |
| Public endpoints | `/actuator/health` only. H2 console enabled **only** in the `dev` profile. |
| Transport | TLS required outside dev; may be terminated at a load balancer. HTTP Basic without TLS is not acceptable. |
| Logging (A-17) | Log: authentication failures (username, source IP), 404s on task access (user id, task id), 409s, 500s. **Never log** task titles, descriptions, passwords or `Authorization` headers (NFR-08). |
| Brute-force protection | Not in scope; recommend rate limiting at the gateway/load balancer (T-03). |

---

## 8. Concurrency – Optimistic Locking (BR-15, NFR-07)

- `task.version` (BIGINT) is mapped with JPA `@Version`. It is returned in every `TaskResponse` and **required** in `UpdateTaskRequest`.
- Two-step check:
  1. **Explicit check** in the service: request version ≠ stored version ⇒ 409. This catches the common case (user B saves after user A, using a stale copy). Hibernate alone would not catch this, because it compares against the version it just loaded, not the client's.
  2. **Implicit check** by Hibernate at flush: catches the narrow race between load and commit.
- The 409 body includes `currentTask`, so the client can show the newer values and let the user re-submit using the new `version` (BR-15 "warned and can review before saving again"; A-03).
- A no-change save does not bump the version (AC-02.7).
- DELETE does not take a version from the client: the requirements define no client-side conflict rule for delete. Hibernate still checks the loaded version when it deletes. If that check fails, the service re-reads (§2.7): task already deleted elsewhere ⇒ 404, as AC-03.4 requires; task changed elsewhere between load and delete ⇒ 409 with `currentTask`. (A client-supplied version can be added later as `If-Match` if the PO wants it.)

## 9. Idempotent Create (BR-21, AC-01.9, EC-05)

- The client generates a key (a UUID is recommended) **once per create form submission** and sends it as the `Idempotency-Key` header; retries and double-clicks reuse it.
- The header is **required** on `POST /api/v1/tasks` so the BR-21 guarantee is enforced by the server, not left to client discipline. Format: 1–64 characters `[A-Za-z0-9_-]`.
- The key is stored on the task row with a unique constraint on `(owner_id, idempotency_key)`. Keys are scoped per user, so two users cannot collide.
- A repeat with the same key returns the **original** task (200, `Idempotent-Replayed: true`) whatever the second body contains. The race between two simultaneous identical requests is resolved by the unique constraint (second insert fails → re-read → replay).
- **Window (A-05)**: the key lives as long as the task. After the task is deleted, the same key would create a new task – acceptable, because a deliberate re-create after delete is not a double-submit.
- No separate idempotency table, no expiry job: simplest design that meets the rule (T-05).

## 10. Time and Timestamps (A-08, A-09)

- All timestamps are generated by the service from an injected UTC `Clock`, truncated to milliseconds, stored as `TIMESTAMP WITH TIME ZONE`, and returned as ISO-8601 UTC strings (`2026-12-18T10:15:30.123Z`). Clients convert to the user's local time for display.
- `updatedAt` changes when, and only when, at least one of title, description, priority or status actually changes.
- `completedAt`: set on any transition into COMPLETED (including creation as COMPLETED); cleared on any transition out of COMPLETED; **unchanged** when other fields of a COMPLETED task are edited.

---

## 11. SOLID Application

| Principle | Application |
|---|---|
| **S**ingle responsibility | Controller = HTTP mapping; `TaskService` = use-case orchestration and rules; `Task` = its own invariants; repository = persistence; `TaskMapper` = representation; `GlobalExceptionHandler` = error translation; `CurrentUserProvider` = identity lookup. |
| **O**pen/closed | Search criteria are small `Specification`s combined by the service; a new filter (e.g. due date later) is a new specification without editing existing ones. New error types are new `ErrorCode` values plus a handler method. |
| **L**iskov substitution | Repositories are interfaces with Spring-generated implementations; tests substitute mocks or real JPA slices without behavioural surprises. Principal type `AuthenticatedUser` is a proper `UserDetails`. |
| **I**nterface segregation | `TaskRepository` exposes only owner-scoped finders plus the standard methods; `CurrentUserProvider` exposes one method; the service does not depend on the full `SecurityContext`. |
| **D**ependency inversion | `TaskService` depends on abstractions it can be given in tests: `TaskRepository` (interface), `Clock`, `CurrentUserProvider`. Configuration wires concrete implementations. |

---

## 12. Design Trade-offs

| ID | Decision | Alternative(s) | Why this choice | Consequence / when to revisit |
|---|---|---|---|---|
| T-01 | **H2** for dev and test | PostgreSQL everywhere (e.g. Testcontainers) | Mandated; zero setup; fast tests. | **Not suitable for production.** Embedded H2 cannot meet NFR-05 (99.5% availability – no replication/failover, ties DB to one app instance) or NFR-11 (recoverability – no managed backups/point-in-time recovery). Production should use a managed RDBMS (PostgreSQL recommended). Mitigation now: portable JPA, standard SQL in Flyway scripts, no H2-specific features; run H2 in PostgreSQL compatibility mode in tests. Residual risk: behaviour differences (collation, `LOWER` on non-ASCII, timestamp precision) – add a Testcontainers PostgreSQL test suite before go-live. |
| T-02 | `LIKE '%text%'` search on `LOWER(title)`/`LOWER(description)` | Full-text index, trigram index, search engine | Exact match to BR-16 (phrase, partial, case-insensitive, accent-sensitive); no extra infrastructure. | Cannot use a B-tree index; scans the caller's rows only (≤ 10,000, already narrowed by the `owner_id` index). Expected well under 2 s (NFR-04) – verify with the performance test. If it is not, add a PostgreSQL `pg_trgm` index; no API change. |
| T-03 | Stateless **HTTP Basic** | Session cookie + login endpoint; JWT/OAuth2 | Least code; no token lifecycle; suits an API-only scope. | Credentials sent on every call (TLS mandatory); no server-side sign-out or session timeout; client must store credentials securely. Revisit when VQ-01 is answered – switching to session or OAuth2 changes only `SecurityConfig` and `CurrentUserProvider`. |
| T-04 | Offset pagination, default 20, max 100 per page | Return all 10,000; cursor/keyset pagination | Keeps responses small (EC-28) and is simple for clients. `totalElements` gives counts. | Offset paging can shift if tasks are added while paging; acceptable for a personal list. Keyset paging possible later on `(created_at, id)`. |
| T-05 | Idempotency key stored on the task row | Separate idempotency table with expiry and stored response | One column + one unique constraint; no cleanup job. | Same key with a different body returns the original task silently; key forgotten after delete. Acceptable for double-submit protection. |
| T-06 | Full-replacement `PUT` for updates (all four editable fields + version) | `PATCH` (partial), separate status/priority endpoints | One update path, one validation set, simple no-change detection. | Client sends the whole task to change one field (it already has it from GET). |
| T-07 | Concrete `TaskService`, no interface | Interface + `Impl` | One implementation; avoid ceremony. | Extract an interface if a second implementation appears. |
| T-08 | `ownerId` as a plain FK column on `Task` (no `@ManyToOne`) | JPA association to `UserAccount` | Tasks never need user data; avoids lazy-loading pitfalls. | Joins to users must be written explicitly if ever needed. |
| T-09 | Sequential numeric task ids | UUIDs | Simple, compact, natural tie-break for ordering. | Ids are guessable, but ownership checks + uniform 404 reveal nothing (AC-10.2). |
| T-10 | Hard delete | Soft delete flag | BR-14 says deletion is permanent; soft delete would retain private data. | Data remains in backups until they expire (A-14). |

---

## 13. Assumptions

Design-level assumptions for questions the requirements leave open (BA validation review). None changes a business requirement; each is isolated so it is cheap to change.

| ID | Open question | Assumption made | Where it lives / how to change |
|---|---|---|---|
| A-01 (VQ-01) | Account lifecycle | Accounts are pre-provisioned (dev seed data; ops script elsewhere). No registration, password reset, sign-out endpoint or session timeout – stateless HTTP Basic. | `SecurityConfig`, `user` package. Adding registration = new endpoint + service in `user`; no task changes. |
| A-02 (VQ-02) | Client platform | REST/JSON API consumed by a separate client; no UI in scope. Client is responsible for FR-13 confirmation dialog, FR-20 messages, AC-02.3/03.3 cancel, AC-09.3 visible criteria, NFR-01/02/09 usability and WCAG. | Whole document. CORS origins via property. |
| A-03 (VQ-03) | After a conflict warning | 409 returns the current saved task; the user reviews and re-submits with the new version. No automatic merge, no forced overwrite. | `TaskService` + `GlobalExceptionHandler`. |
| A-04 (VQ-04) | AC-08.6 vs BR-24 refresh | Purely a client concern for an API: the server returns current data on every request and holds no view state. After an update the client decides whether to re-run the list query. | Client. |
| A-05 (VQ-05) | Double-submit window | No time window: one task per idempotency key for as long as that task exists. | `TaskService`, `task.idempotency_key`. A time window could be added with a check on `created_at`. |
| A-06 (VQ-06) | Description whitespace, line breaks, counting | Description not trimmed; empty/whitespace-only description stored as `null` (= cleared). Title may contain line breaks (BR-04 "any characters"). Lengths counted in Unicode code points; title trimmed before counting. | `TaskService` normalisation; `MaxCodePoints`. |
| A-07 | Base package / naming | `com.taskmanagement`, API prefix `/api/v1`. | Cosmetic. |
| A-08 (VQ-08) | What updates `lastUpdated`; completion time on editing a COMPLETED task | `updatedAt` changes only when title, description, priority or status actually changes. `completedAt` is untouched when a COMPLETED task's other fields are edited. | `Task` apply-edit behaviour. |
| A-09 (VQ-09) | Time zone / format | Stored and returned in UTC, ISO-8601, millisecond precision. Display time zone is the client's job. | `ClockConfig`, Jackson defaults. |
| A-10 (VQ-10) | 10,000 tasks: cap or target? | Performance target only; no hard cap enforced. | Could add a count check in `TaskService.create`. |
| A-11 (VQ-11) | Ordering tie-break | `created_at DESC, id DESC` (later-inserted first when timestamps are equal). | `TaskService` sort constant. |
| A-12 (VQ-12) | "Not found" vs "access denied" | 404 `TASK_NOT_FOUND` in all cases. | `TaskRepository` owner-scoped finders. |
| A-14 (VQ-14) | Backups vs permanent delete | Row is hard-deleted immediately; copies in backups expire with the backup retention set by Operations (NFR-11). No purge-from-backup process. | Operations policy. |
| A-15 (VQ-15) | Privacy of account data | Store only username, password hash and created time. No email, name or other personal data. | `user_account` table. |
| A-17 (VQ-17) | Security logging | As in Section 7: log auth failures, 404/409/500 with ids only; never task text or credentials. Standard application logs; no dedicated audit store. | Logging config, `GlobalExceptionHandler`. |
| A-18 (VQ-18/19) | Write response times, peak concurrent users | No numeric target; assume modest load (tens of concurrent users). Stateless API scales horizontally **once an external database replaces embedded H2**. Design goal: writes < 500 ms at p95 under that load – to be confirmed. | Infrastructure sizing. |

---

## 14. Requirements Traceability

### 14.1 Functional requirements

| Req | Component(s) | Endpoint |
|---|---|---|
| FR-01 Create task | `TaskController`, `TaskService.create`, `Task` | `POST /api/v1/tasks` |
| FR-02 Title required | `CreateTaskRequest` / `UpdateTaskRequest` (`@NotBlankText`), `Task` title guard, DB NOT NULL + `ck_task_title_not_empty` | `POST`, `PUT` |
| FR-03 Optional description | DTOs, nullable column | `POST`, `PUT` |
| FR-04 Priority LOW/MEDIUM/HIGH | `TaskPriority`, Jackson enum handling, DB CHECK | `POST`, `PUT` |
| FR-05 Status TODO/IN_PROGRESS/COMPLETED | `TaskStatus`, DB CHECK | `POST`, `PUT` |
| FR-06 Defaults MEDIUM / TODO | `TaskService.create` | `POST` |
| FR-07 View list | `TaskService.search` | `GET /api/v1/tasks` |
| FR-08 View one task | `TaskService.get` | `GET /api/v1/tasks/{id}` |
| FR-09 Update title/description/priority/status | `TaskService.update`, `Task` apply-edit | `PUT /api/v1/tasks/{id}` |
| FR-10 Change priority | as FR-09 | `PUT` |
| FR-11 Change status (any → any) | `Task` apply-edit (no transition restrictions) | `PUT` |
| FR-12 Permanent delete | `TaskService.delete` (hard delete; race handling §2.7) | `DELETE /api/v1/tasks/{id}` |
| FR-13 Confirm before delete | Client (A-02) | — |
| FR-14 Free-text search | `TaskSpecifications.textContains` | `GET /api/v1/tasks?q=` |
| FR-15 Filter by statuses | `TaskSpecifications.statusIn` | `GET /api/v1/tasks?status=` |
| FR-16 Filter by priorities | `TaskSpecifications.priorityIn` | `GET /api/v1/tasks?priority=` |
| FR-17 Combine status + priority | AND of specifications | `GET /api/v1/tasks` |
| FR-18 Combine search + filters | AND of specifications | `GET /api/v1/tasks` |
| FR-19 Clear search/filters | Omit parameters (stateless) | `GET /api/v1/tasks` |
| FR-20 "No matches" message | Empty `content` returned; message shown by client | `GET /api/v1/tasks` |
| FR-21 Created/updated/completed times | `Task`, `Clock`, `TaskResponse` | all task responses |
| FR-22 Sign-in; own tasks only | `SecurityConfig`, `CurrentUserProvider`, owner-scoped queries | all `/api/**` |
| FR-23 Newest first | Fixed sort in `TaskService.search` | `GET /api/v1/tasks` |
| FR-24 Success/failure feedback with reason | Status codes, `GlobalExceptionHandler` problem details | all |

### 14.2 Business rules

| Rule | Enforced by |
|---|---|
| BR-01 / BR-02 One valid priority / status | Enums, non-null fields, DB NOT NULL + CHECK |
| BR-03 Non-blank title | `@NotBlankText` on create and update; `Task` title guard; DB NOT NULL + `ck_task_title_not_empty` |
| BR-04 Length limits, any characters | `@MaxCodePoints`; Unicode-safe columns (see database design) |
| BR-05 Trim title | `TaskService` normalisation |
| BR-06 Duplicate titles allowed | No unique constraint on title |
| BR-07 / BR-08 Defaults | `TaskService.create` |
| BR-09 Create in any status | `CreateTaskRequest.status` accepts all values |
| BR-10 Any transition | `Task` apply-edit – no transition table |
| BR-11 COMPLETED editable | No status check on update |
| BR-12 System timestamps; no-change save | No setters/DTO fields for timestamps; no-change detection in `Task`/`TaskService` |
| BR-13 Completion time | `Task` create factory and apply-edit |
| BR-14 Confirmation, permanent delete | Client dialog (A-02); hard delete |
| BR-15 No silent overwrite | `@Version` + explicit version check; 409 with `currentTask` |
| BR-16 Phrase, partial, case-insensitive, accent-sensitive | `textContains`: `LOWER(col) LIKE LOWER(:p) ESCAPE '\'` with `%`, `_`, `\` escaped; no accent folding |
| BR-17 Empty search = all | Service skips `textContains` for blank `q` |
| BR-18 AND across, OR within | Specification composition; `IN` for multi-values |
| BR-19 Fixed newest-first order | Fixed sort; no `sort` parameter accepted |
| BR-20 Owner-only access | Owner-scoped repository methods; uniform 404 |
| BR-21 No duplicate on double-submit | Required `Idempotency-Key`; unique `(owner_id, idempotency_key)` |
| BR-22 Search ≤ 200 characters | `@MaxCodePoints(200)` on `q` |
| BR-23 COMPLETED shown by default | No default status filter |
| BR-24 Refresh; selections not remembered | Stateless API stores no view state |

### 14.3 Non-functional requirements

| NFR | Design response |
|---|---|
| NFR-01, 02, 09 | Client responsibility (A-02); API uses the exact enum labels consistently. |
| NFR-03 | Plain-language `detail` and field messages in problem details. |
| NFR-04 | Owner index, pagination, bounded per-user scan; verified by performance test (T-02). |
| NFR-05 | Stateless app, health endpoint; requires production RDBMS (T-01). |
| NFR-06 | DB constraints, transactions, no sanitising/alteration of text. |
| NFR-07 | Optimistic locking (Section 8). |
| NFR-08 | Owner-scoped queries, uniform 404, no task text in logs. |
| NFR-10 | No per-user cap; indexes sized for 10,000 tasks per user. |
| NFR-11 | Production RDBMS with backups (T-01); target set by Operations. |
| NFR-12 | Tasks kept until deleted; hard delete. |

---

## 15. Change Log

| Version | Date | Change | Reason |
|---|---|---|---|
| 0.1 | 2026-12-18 | Initial design. | — |
| 0.2 | 2026-12-19 | Title check changed from `@NotBlank` to `@NotBlankText`; entity title guard added; DB constraint `ck_task_title_not_empty` added (migration V3). | Code review M-1: a title of only Unicode spaces passed `@NotBlank` (which uses `trim()`), was stripped to empty by the service, and was saved, breaking BR-03 / AC-01.4. |
| 0.2 | 2026-12-19 | Delete now flushes inside its transaction and resolves a concurrent-change failure to 404 (already deleted) or 409 (changed); delete moved to a programmatic transaction (§2.7, §4.1, §8). | Code review M-4: a delete that lost a race returned 409, but AC-03.4 requires "task no longer exists" (404). |
