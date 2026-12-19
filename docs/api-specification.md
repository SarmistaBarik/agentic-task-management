# Task Management System – REST API Specification

| Item | Value |
|---|---|
| Document type | API contract |
| Status | DRAFT – for Engineering Manager approval |
| Version | 0.2 |
| Date | 2026-12-18 (revised 2026-12-19) |
| Source | `docs/requirements.md` v1.0; design decisions in `docs/design.md` |
| Revision 0.2 | DELETE can return 409; title whitespace rule clarified. See Section 4, Change Log. |

---

## 1. Conventions

| Topic | Convention |
|---|---|
| Base path | `/api/v1` |
| Format | `application/json; charset=UTF-8` for requests and successful responses; `application/problem+json` for errors. |
| Authentication | HTTP Basic (`Authorization: Basic …`) over HTTPS on every `/api/**` request. Missing or invalid credentials → 401. |
| Timestamps | ISO-8601 UTC with milliseconds, e.g. `"2026-12-18T10:15:30.123Z"`. |
| Enums | Exact upper-case values: priority `LOW`, `MEDIUM`, `HIGH`; status `TODO`, `IN_PROGRESS`, `COMPLETED`. Any other value (including lower case) → 400. |
| Ids | Positive 64-bit integers. |
| Character limits | Counted in Unicode code points (an emoji counts as 1). |
| Unknown JSON fields | Ignored (e.g. a client sending `createdAt` cannot change it – BR-12). |
| Ownership | A caller only ever sees or changes their own tasks. Another user's task behaves exactly as a non-existent task (404). |

### 1.1 Task resource (`TaskResponse`)

```json
{
  "id": 42,
  "title": "Prepare quarterly report",
  "description": "Include the invoice summary.",
  "priority": "HIGH",
  "status": "IN_PROGRESS",
  "createdAt": "2026-12-18T09:00:00.000Z",
  "updatedAt": "2026-12-18T10:15:30.123Z",
  "completedAt": null,
  "version": 3
}
```

| Field | Type | Notes |
|---|---|---|
| `id` | integer | Read-only. |
| `title` | string | 1–200 characters, trimmed. |
| `description` | string \| null | 0–5,000 characters; `null` when absent. |
| `priority` | enum | Always present (BR-01). |
| `status` | enum | Always present (BR-02). |
| `createdAt` | timestamp | Read-only (BR-12). |
| `updatedAt` | timestamp | Read-only; changes only when an editable field changes (BR-12). |
| `completedAt` | timestamp \| null | Read-only; non-null exactly when status is `COMPLETED` (BR-13). |
| `version` | integer | Concurrency token; must be echoed back on update (BR-15). |

### 1.2 Error format (all endpoints)

RFC 7807 problem details with extension members `code` (stable, machine-readable) and `errors` (validation only). `detail` and `errors[].message` are plain language and safe to show to users (NFR-03).

```json
{
  "type": "https://taskmanagement.example/problems/validation-failed",
  "title": "Validation failed",
  "status": 400,
  "detail": "One or more fields are invalid. Correct them and try again.",
  "instance": "/api/v1/tasks",
  "code": "VALIDATION_FAILED",
  "errors": [
    { "field": "title", "message": "Title must be 200 characters or fewer." },
    { "field": "priority", "message": "Priority must be one of: LOW, MEDIUM, HIGH." }
  ]
}
```

| HTTP | `code` | When |
|---|---|---|
| 400 | `VALIDATION_FAILED` | Field rule broken, invalid enum value, missing/invalid `Idempotency-Key`, invalid query parameter. |
| 400 | `MALFORMED_REQUEST` | Unparseable JSON; non-numeric id. |
| 401 | `UNAUTHENTICATED` | No or wrong credentials. Response includes `WWW-Authenticate: Basic realm="task-management"`. Body never contains task data. |
| 404 | `TASK_NOT_FOUND` | Task does not exist, was deleted, or belongs to another user. `detail`: "This task no longer exists or is not available." |
| 405 | `METHOD_NOT_ALLOWED` | Unsupported HTTP method on a path. |
| 409 | `TASK_VERSION_CONFLICT` | Update based on an out-of-date version, or a task changed by another request while being deleted. Includes `currentTask`. |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Request body not JSON. |
| 500 | `INTERNAL_ERROR` | Unexpected failure. Includes `correlationId`; no internals. |

### 1.3 Endpoint summary

| # | Method | Path | Purpose | FRs |
|---|---|---|---|---|
| 1 | POST | `/api/v1/tasks` | Create a task | FR-01–FR-06, FR-21, FR-24 |
| 2 | GET | `/api/v1/tasks` | List, search and filter own tasks | FR-07, FR-14–FR-20, FR-23 |
| 3 | GET | `/api/v1/tasks/{id}` | Get one task | FR-08, FR-21 |
| 4 | PUT | `/api/v1/tasks/{id}` | Update a task | FR-09–FR-11, FR-21, FR-24 |
| 5 | DELETE | `/api/v1/tasks/{id}` | Permanently delete a task | FR-12, FR-24 |
| 6 | GET | `/api/v1/users/me` | Confirm sign-in / current user | FR-22 |
| — | GET | `/actuator/health` | Health probe (no auth, no data) | NFR-05 |

---

## 2. Endpoints

### 2.1 Create a task — `POST /api/v1/tasks`

**Auth:** required.

**Headers**

| Header | Required | Notes |
|---|---|---|
| `Idempotency-Key` | Yes | 1–64 chars `[A-Za-z0-9_-]`; client generates once per create submission (UUID recommended) and reuses it on retry/double-click (BR-21). |
| `Content-Type` | Yes | `application/json` |

**Request body (`CreateTaskRequest`)**

| Field | Type | Required | Rules |
|---|---|---|---|
| `title` | string | Yes | Not empty/whitespace-only (BR-03); Unicode spaces such as U+2003 and U+3000 count as whitespace, so a title made only of them is rejected with `400 VALIDATION_FAILED`, "Title is required."; ≤ 200 characters after trimming (BR-04); trimmed before saving (BR-05); duplicates allowed (BR-06). |
| `description` | string \| null | No | ≤ 5,000 characters (BR-04). Empty or whitespace-only is stored as `null`. |
| `priority` | enum | No | Default `MEDIUM` (BR-07). |
| `status` | enum | No | Default `TODO` (BR-08); any value allowed, including `COMPLETED` (BR-09). |

```http
POST /api/v1/tasks
Authorization: Basic YWxpY2U6c2VjcmV0
Idempotency-Key: 7f1c2a9e-3b5d-4c61-9f0e-2d8a1b4c6e10
Content-Type: application/json

{
  "title": "  Prepare quarterly report ",
  "description": "Include the invoice summary.",
  "priority": "HIGH",
  "status": "TODO"
}
```

**Responses**

`201 Created` — new task. Header `Location: /api/v1/tasks/42`.

```json
{
  "id": 42,
  "title": "Prepare quarterly report",
  "description": "Include the invoice summary.",
  "priority": "HIGH",
  "status": "TODO",
  "createdAt": "2026-12-18T09:00:00.000Z",
  "updatedAt": "2026-12-18T09:00:00.000Z",
  "completedAt": null,
  "version": 0
}
```

Minimal body `{"title":"Buy stationery"}` → 201 with `"priority":"MEDIUM"`, `"status":"TODO"` (AC-01.2, AC-01.3).
Body with `"status":"COMPLETED"` → 201 with `completedAt` equal to `createdAt` (AC-01.8).

`200 OK` — replay: a task already exists for this user with this `Idempotency-Key`. Header `Idempotent-Replayed: true`, `Location` as above; body is the **original** task (AC-01.9).

`400 VALIDATION_FAILED` examples:

| Input | `errors[]` |
|---|---|
| `"title": "   "` or missing | `{ "field": "title", "message": "Title is required." }` (AC-01.4) |
| 201-character title | `{ "field": "title", "message": "Title must be 200 characters or fewer." }` (AC-01.5) |
| 5,001-character description | `{ "field": "description", "message": "Description must be 5000 characters or fewer." }` (AC-01.5) |
| `"priority": "URGENT"` | `{ "field": "priority", "message": "Priority must be one of: LOW, MEDIUM, HIGH." }` (AC-01.6) |
| `"status": "DONE"` | `{ "field": "status", "message": "Status must be one of: TODO, IN_PROGRESS, COMPLETED." }` (AC-01.6) |
| No `Idempotency-Key` | `{ "field": "Idempotency-Key", "message": "Idempotency-Key header is required." }` |

`401 UNAUTHENTICATED` (AC-10.3).

**Satisfies:** FR-01–FR-06, FR-21, FR-24; AC-01.1–AC-01.9.

---

### 2.2 List, search and filter tasks — `GET /api/v1/tasks`

**Auth:** required. Returns only the caller's tasks (AC-07.7, AC-10.1).

**Query parameters**

| Parameter | Type | Repeatable | Default | Rules |
|---|---|---|---|---|
| `q` | string | No | none | Trimmed; blank → no text search (BR-17). ≤ 200 characters after trimming, else 400 (BR-22, AC-07.10). Matched as one phrase, partial, case-insensitive, accent-sensitive, against title OR description (BR-16). `%`, `_`, `*`, `"`, `&`, `\` are literal (AC-07.6). |
| `status` | enum | Yes (`status=TODO&status=IN_PROGRESS`); comma-separated also accepted | all | OR within the list (BR-18). Invalid value → 400 listing allowed values. |
| `priority` | enum | Yes | all | OR within the list (BR-18). |
| `page` | integer | No | `0` | ≥ 0. |
| `size` | integer | No | `20` | 1–100. |

- Different criteria combine with **AND** (FR-17, FR-18). Selecting all values of a filter equals no filter (BR-18, EC-24).
- Order is always `createdAt` descending, then `id` descending (FR-23, BR-19). No `sort` parameter; if sent it is ignored.
- Clearing search and filters = calling without `q`/`status`/`priority` (FR-19, AC-09.2). The server remembers nothing between calls (BR-24, AC-08.7).
- Status counts (BO-03) can be obtained with `?status=X&size=1` and reading `page.totalElements`.

```http
GET /api/v1/tasks?q=report&priority=HIGH&status=TODO&status=IN_PROGRESS&page=0&size=20
Authorization: Basic YWxpY2U6c2VjcmV0
```

**Response `200 OK` (`TaskPageResponse`)**

```json
{
  "content": [
    {
      "id": 42,
      "title": "Prepare quarterly report",
      "description": "Include the invoice summary.",
      "priority": "HIGH",
      "status": "IN_PROGRESS",
      "createdAt": "2026-12-18T09:00:00.000Z",
      "updatedAt": "2026-12-18T10:15:30.123Z",
      "completedAt": null,
      "version": 3
    }
  ],
  "page": {
    "number": 0,
    "size": 20,
    "totalElements": 1,
    "totalPages": 1
  },
  "criteria": {
    "q": "report",
    "status": ["TODO", "IN_PROGRESS"],
    "priority": ["HIGH"]
  }
}
```

- `criteria` echoes the normalised criteria actually applied, which helps the client show active criteria (AC-09.3).
- No match → `200` with `"content": []` and `totalElements: 0`; the client shows "no matching tasks" (FR-20, AC-07.4, AC-08.5) or, with no criteria, the empty-list message (AC-06.2).
- A page beyond the last → `200` with empty `content`.

**Errors:** `400 VALIDATION_FAILED` (`q` too long, bad enum, bad `page`/`size`), `401`.

**Satisfies:** FR-07, FR-14–FR-20, FR-23; AC-06.1–06.3, 06.5, AC-07.1–07.10, AC-08.1–08.5, AC-09.1–09.2, AC-10.1.

---

### 2.3 Get a task — `GET /api/v1/tasks/{id}`

**Auth:** required.

```http
GET /api/v1/tasks/42
Authorization: Basic YWxpY2U6c2VjcmV0
```

**Responses:** `200 OK` with `TaskResponse` (all attributes incl. timestamps – AC-01.7, AC-06.4). `404 TASK_NOT_FOUND` (missing, deleted, or another user's – AC-10.2). `400 MALFORMED_REQUEST` (non-numeric id). `401`.

**Satisfies:** FR-08, FR-21; AC-01.7, AC-06.4, AC-10.2.

---

### 2.4 Update a task — `PUT /api/v1/tasks/{id}`

**Auth:** required. Full replacement of the editable fields.

**Request body (`UpdateTaskRequest`)**

| Field | Type | Required | Rules |
|---|---|---|---|
| `title` | string | Yes | As create (BR-03–BR-05). Blank → 400 and the stored title is unchanged (AC-02.2). |
| `description` | string \| null | No | As create. `null`, missing, empty or whitespace-only clears it. |
| `priority` | enum | Yes | No default on update. |
| `status` | enum | Yes | Any transition allowed (BR-10), COMPLETED tasks editable (BR-11). |
| `version` | integer | Yes | The `version` from the copy the user edited (BR-15). |

```http
PUT /api/v1/tasks/42
Authorization: Basic YWxpY2U6c2VjcmV0
Content-Type: application/json

{
  "title": "Prepare quarterly report",
  "description": "Include the invoice summary.",
  "priority": "HIGH",
  "status": "COMPLETED",
  "version": 3
}
```

**Behaviour**

| Situation | Result |
|---|---|
| Something changed | `200 OK`, new values, `updatedAt` = now, `version` + 1 (AC-02.1, AC-04.1, AC-05.1). |
| Status changes into `COMPLETED` | `completedAt` = now (AC-05.2, AC-05.4). |
| Status changes out of `COMPLETED` | `completedAt` = `null` (AC-05.3). |
| Other fields of a `COMPLETED` task change | Allowed; `completedAt` unchanged (AC-02.6). |
| Nothing changed (incl. same status) | `200 OK`, task returned as stored; `updatedAt` and `version` unchanged (AC-02.7, EC-08, EC-12). |
| `version` older than stored | `409 TASK_VERSION_CONFLICT`, nothing saved (AC-02.5). |
| Task missing / deleted / another user's | `404 TASK_NOT_FOUND`, nothing created or changed (AC-02.4, AC-10.2). |

**Response `200 OK`**

```json
{
  "id": 42,
  "title": "Prepare quarterly report",
  "description": "Include the invoice summary.",
  "priority": "HIGH",
  "status": "COMPLETED",
  "createdAt": "2026-12-18T09:00:00.000Z",
  "updatedAt": "2026-12-18T11:02:00.000Z",
  "completedAt": "2026-12-18T11:02:00.000Z",
  "version": 4
}
```

**Response `409 Conflict`**

```json
{
  "type": "https://taskmanagement.example/problems/task-version-conflict",
  "title": "Task was changed elsewhere",
  "status": 409,
  "detail": "This task was changed after you opened it. Review the latest version and save again.",
  "instance": "/api/v1/tasks/42",
  "code": "TASK_VERSION_CONFLICT",
  "currentTask": {
    "id": 42,
    "title": "Prepare Q4 report",
    "description": "Include the invoice summary.",
    "priority": "MEDIUM",
    "status": "IN_PROGRESS",
    "createdAt": "2026-12-18T09:00:00.000Z",
    "updatedAt": "2026-12-18T10:59:12.004Z",
    "completedAt": null,
    "version": 4
  }
}
```

The client shows `currentTask`, lets the user re-apply their edits, and re-submits with `"version": 4`.

**Errors:** `400 VALIDATION_FAILED` (incl. missing `version`, `priority` or `status`), `401`, `404`, `409`.

**Satisfies:** FR-09–FR-11, FR-21, FR-24; AC-02.1, 02.2, 02.4–02.7, AC-04.1, AC-04.3, AC-05.1–05.4.

---

### 2.5 Delete a task — `DELETE /api/v1/tasks/{id}`

**Auth:** required. Deletes immediately and permanently (FR-12, BR-14). The confirmation step (FR-13, AC-03.1, AC-03.3, AC-03.5 wording) is performed by the client **before** calling this endpoint.

```http
DELETE /api/v1/tasks/42
Authorization: Basic YWxpY2U6c2VjcmV0
```

**Responses:**

| Status | Code | When |
|---|---|---|
| `204 No Content` | — | Deleted; it no longer appears in list/search/filter (AC-03.2). |
| `404 Not Found` | `TASK_NOT_FOUND` | Already deleted, including by another request at the same moment, or another user's task (AC-03.4, AC-10.2). |
| `409 Conflict` | `TASK_VERSION_CONFLICT` | The task was changed by another request between being loaded and being deleted. Nothing is deleted. The body includes `currentTask`, the same shape as the update conflict in §2.4 (BR-15). Rare: only in a narrow race. |
| `401 Unauthorized` | `UNAUTHENTICATED` | Missing or invalid credentials (AC-10.3). |

DELETE takes no version from the client. The 409 comes from the server's own check of the version it loaded (design §2.7).

**Satisfies:** FR-12, FR-24; BR-15; AC-03.2, AC-03.4, AC-03.5 (no recovery endpoint exists), AC-10.2.

---

### 2.6 Current user — `GET /api/v1/users/me`

**Auth:** required. Used by the client to check credentials at sign-in.

**Response `200 OK`**

```json
{ "username": "alice" }
```

`401 UNAUTHENTICATED` if credentials are wrong.

**Satisfies:** FR-22 (sign-in), AC-10.3.

---

## 3. Client Responsibilities (not provided by the API)

| Requirement | Client behaviour expected |
|---|---|
| FR-13, AC-03.1, AC-03.3, AC-03.5 | Confirmation dialog stating deletion is permanent; call DELETE only on confirm. |
| AC-02.3 | Cancel = do not call PUT. |
| AC-01.9 / BR-21 | Generate one `Idempotency-Key` per create form submission; reuse it on retries. |
| AC-02.5 / BR-15 | On 409, show `currentTask` and let the user review and resubmit. |
| BR-15 (delete) | On 409 from DELETE, show `currentTask` and ask the user to confirm the deletion again; if they confirm, call DELETE again. |
| FR-20, AC-06.2, AC-07.4, AC-08.5 | Show empty-state / "no matching tasks" messages and a clear option. |
| AC-08.6, AC-08.7, BR-24 | Re-run the list query on refresh or after the user's own changes; start with no criteria each visit. |
| AC-09.3 | Display active criteria (the `criteria` echo helps). |
| EC-04 | Render all text as plain text (never as HTML). |
| NFR-01, NFR-02, NFR-09 | Usability, consistent labels, WCAG 2.1 AA. |

---

## 4. Change Log

| Version | Date | Change | Reason |
|---|---|---|---|
| 0.1 | 2026-12-18 | Initial API contract. | — |
| 0.2 | 2026-12-19 | `DELETE /api/v1/tasks/{id}` can return `409 TASK_VERSION_CONFLICT` with `currentTask`; a delete that loses a race with another delete returns `404`. Client guidance added. | Code review M-4 (design §2.7). |
| 0.2 | 2026-12-19 | `title` rule states that Unicode spaces count as whitespace. | Code review M-1. No change for valid requests. |
