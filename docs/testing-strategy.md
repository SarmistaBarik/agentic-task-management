# Task Management System – Testing Strategy

| Item | Value |
|---|---|
| Document type | Testing strategy |
| Status | DRAFT – for Engineering Manager approval |
| Version | 0.2 |
| Date | 2026-12-18 (revised 2026-12-19) |
| Source | `docs/requirements.md` v1.0; `docs/design.md`; `docs/api-specification.md`; `docs/database-design.md` |
| Revision 0.2 | Tests added for code-review fixes M-1 (blank title) and M-4 (delete race). See Section 7, Change Log. |
| Tools | JUnit 5, Mockito, Spring Boot Test, Spring Security Test, AssertJ, H2 (all via `spring-boot-starter-test` / `spring-security-test`) |

---

## 1. Approach

A test pyramid: most behaviour is proven by fast unit tests; Spring slices prove each layer's wiring; a smaller number of full-stack integration tests prove the end-to-end rules that cross layers (security, concurrency, idempotency, transactions).

| Level | Scope | Spring context | Database | Speed | Share |
|---|---|---|---|---|---|
| **Unit** | `Task` entity, `TaskService`, `MaxCodePointsValidator`, `NotBlankTextValidator`, `TaskMapper`, search-term escaping | None | None (repositories mocked with Mockito) | ms | ~55% |
| **Web slice** (`@WebMvcTest`) | `TaskController`, `UserController`, DTO validation, `GlobalExceptionHandler`, `SecurityConfig` | Web layer only; `TaskService` is a `@MockBean` | None | fast | ~20% |
| **Data slice** (`@DataJpaTest`) | `TaskRepository`, `TaskSpecifications`, Flyway schema, DB constraints, `@Version` | JPA only | H2 in-memory (PostgreSQL mode), Flyway applied | fast | ~15% |
| **Integration** (`@SpringBootTest` + MockMvc) | Full request → DB flows | Full | H2 in-memory | slower | ~10% |
| **Performance** (tagged `performance`) | NFR-04 search/filter timing | Full | H2 (indicative) / PostgreSQL (authoritative) | slow, not on every build | few |

Principles:
- Each acceptance criterion has at least one automated test at the **lowest level that can prove it** (Section 5).
- Tests are named after the behaviour and reference the AC/BR id in `@DisplayName`, e.g. `"AC-05.3 reopening a COMPLETED task clears completedAt"`.
- No test depends on another test's data or execution order.
- Time is controlled with a fixed or mutable `Clock` bean – no `Thread.sleep`, no "now ± tolerance" assertions.

---

## 2. Unit Tests (JUnit 5 + Mockito)

### 2.1 `Task` entity (pure Java, no mocks)

| Behaviour | Rules |
|---|---|
| Create sets `createdAt = updatedAt = now`; `completedAt = now` only when created COMPLETED | BR-09, BR-12, BR-13 |
| Apply-edit returns "no change" when all values equal; leaves `updatedAt`, `completedAt` untouched | BR-12, EC-08, EC-12 |
| Apply-edit with any changed field sets `updatedAt = now` | AC-02.1 |
| Transitions: TODO→IN_PROGRESS, IN_PROGRESS→COMPLETED, TODO→COMPLETED, COMPLETED→TODO, COMPLETED→IN_PROGRESS – all allowed, `completedAt` set/cleared correctly | BR-10, BR-13 |
| Editing title of a COMPLETED task keeps `completedAt` | BR-11, A-08 |
| Parameterised test over all 9 status pairs | BR-10 |
| Create and apply-edit refuse an empty or blank title, including Unicode spaces (U+2003, U+3000), with `IllegalArgumentException`; a refused edit leaves title and `updatedAt` unchanged | BR-03 |

### 2.2 `TaskService` (Mockito: `TaskRepository`, `CurrentUserProvider`; fixed `Clock`)

| Behaviour | Rules |
|---|---|
| Create applies defaults MEDIUM / TODO when absent | BR-07, BR-08 |
| Create trims title; whitespace-only description stored as `null` | BR-05, A-06 |
| Create with existing idempotency key returns existing task, `replayed = true`, no save | BR-21 |
| Create race: `save` throws `DataIntegrityViolationException` → re-reads and returns replay | BR-21 |
| Owner id always taken from `CurrentUserProvider`, passed to every repository call (verify with argument captors) | BR-20 |
| Get/update/delete when repository returns empty → `TaskNotFoundException` | AC-02.4, AC-03.4, AC-10.2 |
| Update with stale version → `TaskVersionConflictException` carrying the current task; no save | BR-15 |
| Update with no actual change → no save, version and `updatedAt` unchanged | AC-02.7 |
| Update: `OptimisticLockingFailureException` on flush → 404 if row gone, 409 if present | AC-02.4, AC-02.5 |
| Delete flushes inside its transaction (verify `flush()` called) | design §2.7 |
| Delete: `OptimisticLockingFailureException` on flush → 404 if row gone (deleted elsewhere), 409 carrying the latest task if present (changed elsewhere) | AC-03.4, BR-15 |
| Search: blank `q` → no text specification; criteria composed with AND; fixed sort `createdAt DESC, id DESC` (verify `Pageable` passed) | BR-17, BR-18, BR-19 |

### 2.3 Other units

| Unit | Cases |
|---|---|
| `NotBlankTextValidator` | `null` invalid; empty, ASCII whitespace and Unicode-whitespace-only values (U+2003, U+3000, U+2028) invalid; text with at least one non-whitespace character valid, including emoji and text padded with Unicode spaces | BR-03, AC-01.4 |
| `MaxCodePointsValidator` | `null` valid; exactly 200 code points valid, 201 invalid; 200 emoji valid (400 UTF-16 units); trimming option ignores outer spaces | BR-04, EC-02, EC-03 |
| Search-term escaping (in `TaskSpecifications` helper) | `%`, `_`, `\` escaped; `*`, `"`, `&` unchanged; lower-cased with `Locale.ROOT` | AC-07.6, EC-21 |
| `TaskMapper` | All fields mapped, including `null` description/`completedAt` and `version` | FR-21 |

---

## 3. Slice Tests

### 3.1 `@WebMvcTest(TaskController.class)` with `SecurityConfig` and `GlobalExceptionHandler` imported

`TaskService` is a `@MockBean`. Requests are authenticated with `SecurityMockMvcRequestPostProcessors.user(...)` / a custom `@WithMockAuthenticatedUser` annotation that puts an `AuthenticatedUser` principal (with a user id) into the context.

| Area | Cases |
|---|---|
| Status codes and headers | Create → 201 + `Location`; replay → 200 + `Idempotent-Replayed: true`; update → 200; delete → 204 |
| Validation → 400 problem+json | Blank title; title of only Unicode spaces (U+2003, U+3000) on create and on update → "Title is required."; 201-char title; 5,001-char description; invalid priority/status lists allowed values; missing `Idempotency-Key`; missing `version`; `q` of 201 chars; invalid `status` query value; `size` = 0 or 101 |
| Error mapping | `TaskNotFoundException` → 404 `TASK_NOT_FOUND`; `TaskVersionConflictException` → 409 with `currentTask`; malformed JSON → 400 `MALFORMED_REQUEST`; unexpected exception → 500 with no stack trace |
| Security | No credentials → 401 with `WWW-Authenticate`, body has no task fields; `/actuator/health` open |
| Binding | Repeated and comma-separated `status`/`priority` params bound to sets; read-only fields in body ignored |
| JSON shape | Timestamps serialised as ISO-8601 UTC with `Z`; enums as exact names; `criteria` echo in list response |

### 3.2 `@DataJpaTest` (H2 in-memory, Flyway migrations applied, `ddl-auto=validate`)

| Area | Cases |
|---|---|
| Schema | Context starts → Flyway schema matches entities |
| Owner scoping | `findByIdAndOwnerId` returns empty for another owner's task |
| Specifications | `textContains`: title match, description match, case-insensitive, phrase vs reversed words, accent-sensitive, literal `%`/`_`, null description; `statusIn`/`priorityIn` OR semantics; combined AND; empty inputs = no restriction |
| Ordering | Equal `created_at` values ordered by `id DESC` |
| Pagination | `totalElements` and page contents correct |
| Constraints | Insert violating CHECK on priority/status/completed_at fails; insert with an empty title fails (`ck_task_title_not_empty`, V3); duplicate `(owner_id, idempotency_key)` fails; same key for different owners succeeds; duplicate titles allowed |
| Versioning | Two `EntityManager`s load the same row; second commit throws `OptimisticLockException`; no-change flush does not bump `version` |
| Unicode | 200-emoji title and non-Latin text round-trip unchanged |

---

## 4. Integration Tests (`@SpringBootTest(webEnvironment = MOCK)` + MockMvc)

Full context, real security (HTTP Basic with test users created by a test-data helper), H2 in-memory. A mutable test `Clock` bean (`@TestConfiguration`) lets tests advance time.

| Scenario | Proves |
|---|---|
| Create → get → update → list → delete → get (404) | Whole lifecycle, transactions, response shapes (US-01–US-06) |
| User A creates task; user B lists/searches/filters (not visible), gets/updates/deletes by id (404, body reveals nothing), user A's task unchanged | AC-10.1, AC-10.2, BR-20 |
| Wrong password / no credentials on every endpoint → 401 | AC-10.3 |
| Session 1 and 2 GET the same task (version 0); 1 updates (→ 1); 2 updates with version 0 → 409 with `currentTask` version 1; 2 resubmits with version 1 → 200 | AC-02.5, BR-15, A-03 |
| Task deleted by session 1; session 2 updates → 404, row count unchanged | AC-02.4 |
| Same `Idempotency-Key` POSTed twice sequentially → one row; two threads POST simultaneously (`CountDownLatch`) → one row, one 201 and one 200 | AC-01.9, BR-21 |
| Create COMPLETED; reopen; complete again – timestamps via advancing clock | AC-01.8, AC-05.2, AC-05.3 |
| No-change PUT after advancing the clock → `updatedAt`, `version` unchanged | AC-02.7 |
| Search + filter + pagination over a seeded mixed data set | AC-09.1, FR-18 |
| Deleted task absent from list, search and filter results | AC-03.2 |
| Logs contain no task title/description for 404/409/500 paths (captured with an in-memory log appender) | NFR-08, A-17 |

### 4.1 Performance test (tag `performance`, run nightly / before release)

- Seed one user with 10,000 tasks (realistic title/description lengths, mixed status/priority) plus other users' data.
- Measure list, filter, search-hit and search-miss requests (first page), each run several times after warm-up.
- Pass criterion: every request < 2 s server-side (NFR-04, AC-06.5); report p95.
- H2 results are indicative only. The authoritative run is against the production database engine (PostgreSQL) before go-live (design T-01, T-02).

---

## 5. Test Data Strategy

| Concern | Approach |
|---|---|
| Builders | A `TaskTestDataBuilder` (test sources) with sensible defaults (title "Task n", MEDIUM, TODO, fixed timestamps) and fluent overrides; keeps tests short and intention-revealing. |
| Users | Helper creates users with known BCrypt-hashed passwords per test (unique usernames) – never relies on dev seed data. |
| Isolation | `@DataJpaTest` rolls back each test. Integration tests clean the `task` and `user_account` tables in `@AfterEach` (rather than `@Transactional` tests, so commit-time behaviour such as optimistic locking and unique constraints is exercised realistically). |
| Time | Fixed `Clock` in unit tests; mutable clock bean in integration tests. Timestamps asserted exactly. |
| Boundary data | Parameterised tests (`@ParameterizedTest`, `@CsvSource`/`@MethodSource`) for length limits (0, 1, 199, 200, 201), enums, special characters, emoji, non-Latin scripts, markup-like text (`<script>alert(1)</script>` stored and returned verbatim – EC-04). |
| Large volumes | Bulk insert via `JdbcTemplate` batch for the 10,000-task performance data set. |
| No production data | Test data is synthetic only. |

### 5.1 Build integration

- `mvn test` runs unit and slice tests (Surefire).
- `mvn verify` additionally runs integration tests (Failsafe, `*IT` suffix).
- `performance`-tagged tests are excluded by default and enabled by a Maven profile.
- Coverage target (JaCoCo, optional): ≥ 90% line coverage on `task.domain` and `task.service`; coverage is a guide, the AC mapping below is the real completeness check.

---

## 6. Acceptance Criteria → Test Level

Legend: **U** unit · **W** `@WebMvcTest` · **D** `@DataJpaTest` · **I** `@SpringBootTest` integration · **P** performance · **C** client-side (out of scope for this API; listed so the client team can own it).

| AC | Primary level | Supporting | Notes |
|---|---|---|---|
| AC-01.1 Create with values | I | W, U | |
| AC-01.2 Default MEDIUM | U | I | |
| AC-01.3 Default TODO | U | I | |
| AC-01.4 Blank title rejected | W | U, D | Includes Unicode-space-only titles (W, U); DB rejects an empty title (D) |
| AC-01.5 Length limits | W | U (validator) | 200/201, 5000/5001 boundaries |
| AC-01.6 Invalid enum lists allowed values | W | D (CHECK) | |
| AC-01.7 Creation time visible | I | U | |
| AC-01.8 Create COMPLETED sets completion time | U | I | |
| AC-01.9 Double submit → one task | I | U, D (unique) | Includes concurrent-thread test |
| AC-02.1 Update title/description, `updatedAt` refreshed | U | I | |
| AC-02.2 Clear title rejected, original kept | W | I, U | I asserts stored title unchanged; W covers a Unicode-space title on update; U asserts the entity keeps the original title |
| AC-02.3 Cancel stores nothing | C | — | No API call is made |
| AC-02.4 Update deleted task → "no longer exists" | I | U | |
| AC-02.5 Concurrent edit → conflict warning | I | U, D | |
| AC-02.6 Edit COMPLETED task allowed | U | I | |
| AC-02.7 No-change save keeps `updatedAt` | U | I, D | |
| AC-03.1 Confirmation requested | C | — | |
| AC-03.2 Confirmed delete removes from list/search/filter | I | W | |
| AC-03.3 Cancel delete leaves task | C | — | |
| AC-03.4 Delete again → "no longer exists" | I | U, W | U also covers a concurrent delete race (404, not 409) |
| AC-03.5 Not recoverable; message says permanent | I (no recovery endpoint; row gone) | C (message wording) | |
| AC-04.1 Change priority LOW→HIGH | U | I | |
| AC-04.2 Exactly LOW/MEDIUM/HIGH offered | U (enum values) | C (UI choices) | |
| AC-04.3 Always one priority | D (NOT NULL/CHECK) | W (missing on PUT → 400) | |
| AC-05.1 TODO→IN_PROGRESS | U | I | |
| AC-05.2 →COMPLETED records completion time | U | I | |
| AC-05.3 Reopen clears completion time | U | I | |
| AC-05.4 TODO→COMPLETED directly | U | I | |
| AC-05.5 Exactly three statuses offered | U (enum values) | C (UI choices) | |
| AC-06.1 All statuses incl. COMPLETED listed | D | I | No default filter |
| AC-06.2 Empty list | W (empty `content`) | C (message) | |
| AC-06.3 Newest first | D | U (sort passed) | Includes tie-break |
| AC-06.4 Detail shows all attributes | W | I | |
| AC-06.5 10,000 tasks within 2 s | P | — | Authoritative on production DB engine |
| AC-07.1 Partial title match | D | I | |
| AC-07.2 Case-insensitive | D | | |
| AC-07.3 Description match | D | | |
| AC-07.4 No match → empty result | D | W, C (message) | |
| AC-07.5 Blank search → all (with filters) | U | W | |
| AC-07.6 Special characters literal | D | U (escaping) | |
| AC-07.7 Only own tasks | I | D | |
| AC-07.8 Phrase matching | D | | |
| AC-07.9 Accent-sensitive | D | | Re-run on PostgreSQL before go-live |
| AC-07.10 Search > 200 chars rejected | W | U (validator) | |
| AC-08.1 Filter by status | D | I | |
| AC-08.2 Filter by priority | D | I | |
| AC-08.3 Status AND priority | D | I | |
| AC-08.4 Multiple statuses OR | D | W (binding) | |
| AC-08.5 No match + clear | D | C | Clear = call without params |
| AC-08.6 Drops out on refresh | I | C | I: after update, re-query excludes it |
| AC-08.7 Selections not remembered | C | I (stateless: no params → full list) | |
| AC-09.1 Search + filter combined | D | I | |
| AC-09.2 Clear all → full list | I | C | |
| AC-09.3 Active criteria visible | C | W (`criteria` echo) | |
| AC-10.1 Other users' tasks never listed | I | D | |
| AC-10.2 Other user's task refused, nothing revealed | I | U, W | Body identical to genuine 404 |
| AC-10.3 Not signed in → 401, no data | W | I | |

### 6.1 Coverage of edge cases

Every edge case EC-01–EC-29 is covered by the tests above (EC-18 and EC-30 are out of scope). Explicit additions: EC-01 Unicode-space-only title (U, W, D), EC-15 delete racing with another delete → 404 (U), EC-03 emoji/non-Latin round-trip (D), EC-04 markup stored verbatim (I), EC-06 duplicate titles (D), EC-12 same-status save is a no-change (U), EC-24 all values selected equals no filter (D).

### 6.2 Non-functional checks

| NFR | Test |
|---|---|
| NFR-03 | W: every 400/404/409 response has a non-empty plain-language `detail`/`message` (asserted against `ValidationMessages.properties`). |
| NFR-04 | P (Section 4.1). |
| NFR-06 | D: constraints; I: text round-trips byte-for-byte. |
| NFR-07 | I: concurrent edit scenario. |
| NFR-08 | I: access-control scenarios and log-content check. |
| NFR-01, 02, 09 | Client team (usability and WCAG 2.1 AA testing). |
| NFR-05, 11 | Operational (monitoring, backup/restore drills) – outside automated application tests. |

### 6.3 Known gaps

- **Delete race is tested with mocks only.** The 404/409 recovery after a failed versioned delete is proven by `TaskServiceTest` with a mocked repository. No integration test reproduces the race against a real database, because the timing is hard to make deterministic. The behaviour relies on Hibernate raising an optimistic-lock failure when a versioned `DELETE` affects no rows.
- **H2 only.** All database tests run on H2 in PostgreSQL mode. A PostgreSQL (Testcontainers) suite is still required before go-live (design T-01).

---

## 7. Change Log

| Version | Date | Change | Reason |
|---|---|---|---|
| 0.1 | 2026-12-18 | Initial testing strategy. | — |
| 0.2 | 2026-12-19 | Added `NotBlankTextValidator` unit tests; Unicode-space title tests at web, entity and database level; delete race (404/409) and delete-flush service tests. Updated the AC table (AC-01.4, AC-02.2, AC-03.4) and edge cases (EC-01, EC-15). Added §6.3 Known gaps. | Code review M-1 and M-4. |
