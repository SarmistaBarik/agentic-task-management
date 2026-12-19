# Task Management System – Business Requirements

| Item | Value |
|---|---|
| Document type | Business Requirements Specification |
| Status | APPROVED – baseline for design |
| Version | 1.0 |
| Date | 2026-12-18 |
| Author | Business Analyst |
| Approval | Approved by Product Owner on 2026-12-18. Open questions resolved using the analyst's proposed defaults. |

> **Reading guide.** Requirements stated in the original brief are marked **GIVEN**. Requirements the analyst proposed, which the Product Owner accepted at sign-off, are marked **AGREED**. Where an open question had no proposed answer, the simplest option was adopted at sign-off; these are marked **AGREED (minimal default)** and listed in Section 10.2 so they can be revisited easily. All questions in Section 10 are now resolved.

---

## 1. Project Overview

### 1.1 Business Problem
Users need a simple way to record, organise and track units of work ("tasks"). Today there is no defined system; the brief asks for a Task Management System that lets users create, update and delete tasks, give each task a priority and a status, and find tasks again through search and filtering.

### 1.2 Scope as Stated in the Brief (GIVEN)
1. Create tasks.
2. Update tasks.
3. Delete tasks.
4. Assign priority: LOW, MEDIUM, HIGH.
5. Track status: TODO, IN_PROGRESS, COMPLETED.
6. Search tasks.
7. Filter tasks by status and priority.

### 1.3 Agreed Scope Clarifications
- The system is **multi-user**. Users sign in, and each user sees and manages **only their own tasks** (OQ-01).
- A task has a **title** (required), a **description** (optional), a **priority**, a **status**, and system-recorded **created, last-updated and completed** dates/times (OQ-04, OQ-05).

### 1.4 Out of Scope for This Release
| Topic | Resolved by |
|---|---|
| Administrator role or other special roles | OQ-02 |
| Assigning tasks to other people, sharing, collaboration | OQ-03 |
| Due dates, reminders and notifications | OQ-08, OQ-09 |
| Projects, lists, tags, categories or sub-tasks | OQ-10 |
| Comments, attachments | OQ-11 |
| Recovering deleted tasks (bin / undo / archive) | OQ-15 |
| User-selectable sort order | OQ-18 |
| Remembering search/filter selections between visits | OQ-19 |
| Change history / audit trail (beyond the recorded dates/times) | OQ-21 |
| Account removal and what happens to its tasks | OQ-23 |
| Bulk actions, import/export, reporting/dashboards | OQ-24 |

---

## 2. Business Objectives

| ID | Objective | Success indicator (AGREED) |
|---|---|---|
| BO-01 | Give users a single place to capture the work they need to do. | Users can record a new task in under 30 seconds. |
| BO-02 | Help users focus on what matters most by making priority explicit. | Every task has exactly one priority. |
| BO-03 | Give users visibility of progress by making status explicit. | Every task has exactly one status; users can see at a glance how many tasks are in each status. |
| BO-04 | Let users find any task quickly. | A user can locate a known task via search or filter in under 10 seconds. |
| BO-05 | Keep the task list accurate and current. | Users can correct or remove tasks that are wrong or no longer relevant. |

---

## 3. Stakeholders

### 3.1 Actors (people who interact with the system)

| ID | Actor | Description | Status |
|---|---|---|---|
| A-01 | User | A signed-in person who creates and manages their own tasks. | GIVEN; sign-in AGREED (OQ-01) |
| A-02 | Administrator | A person who manages users or system-wide settings. | OUT OF SCOPE for this release (OQ-02) |
| A-03 | Assignee | A user, other than the creator, responsible for completing a task. | OUT OF SCOPE for this release (OQ-03) |

### 3.2 Stakeholders (people with an interest in the outcome)

| Stakeholder | Interest |
|---|---|
| Product Owner / Sponsor | Defines scope and priorities; signed off this document. |
| End users | Day-to-day usability and reliability. |
| Development team | Clear, testable requirements. |
| QA / Test team | Acceptance criteria and edge cases to test against. |
| Operations / Support | Availability expectations and support for user errors (e.g. accidental deletion, which cannot be undone). |
| Security / Compliance | Task text is treated as private to its owner (OQ-22). |

---

## 4. Functional Requirements

| ID | Requirement | Source | Related stories |
|---|---|---|---|
| FR-01 | The system shall allow a user to create a new task. | GIVEN | US-01 |
| FR-02 | When creating a task, the user shall provide a title. | AGREED (OQ-04) | US-01 |
| FR-03 | The system shall allow a user to optionally provide a description for a task. | AGREED (OQ-04) | US-01, US-02 |
| FR-04 | The system shall allow a user to assign one priority to a task from the set LOW, MEDIUM, HIGH. | GIVEN | US-01, US-04 |
| FR-05 | The system shall record one status for every task from the set TODO, IN_PROGRESS, COMPLETED. | GIVEN | US-01, US-05 |
| FR-06 | The system shall apply default priority MEDIUM and default status TODO to a new task when the user does not supply them. | AGREED (OQ-06, OQ-07) | US-01 |
| FR-07 | The system shall allow a user to view the list of their tasks. | AGREED | US-06 |
| FR-08 | The system shall allow a user to view the full details of a single task. | AGREED | US-06 |
| FR-09 | The system shall allow a user to update a task's title, description, priority and status. | GIVEN; editable attributes AGREED (OQ-12) | US-02 |
| FR-10 | The system shall allow a user to change a task's priority. | GIVEN | US-04 |
| FR-11 | The system shall allow a user to change a task's status to any other status. | GIVEN; transitions AGREED (OQ-13) | US-05 |
| FR-12 | The system shall allow a user to delete a task permanently. | GIVEN; permanence AGREED (minimal default, OQ-15) | US-03 |
| FR-13 | The system shall ask the user to confirm before a task is deleted. | AGREED (OQ-15) | US-03 |
| FR-14 | The system shall allow a user to search their tasks using free text across title and description. | GIVEN; scope AGREED (OQ-16) | US-07 |
| FR-15 | The system shall allow a user to filter tasks by one or more statuses. | GIVEN; multi-select AGREED (OQ-17) | US-08 |
| FR-16 | The system shall allow a user to filter tasks by one or more priorities. | GIVEN; multi-select AGREED (OQ-17) | US-08 |
| FR-17 | The system shall allow a user to combine status and priority filters, returning only tasks matching both. | AGREED (OQ-17) | US-08 |
| FR-18 | The system shall allow a user to combine search text with filters, returning only tasks matching all criteria. | AGREED (OQ-17) | US-09 |
| FR-19 | The system shall allow a user to clear search text and filters to return to the full task list. | AGREED | US-09 |
| FR-20 | The system shall show a clear message when no tasks match the search and/or filters. | AGREED | US-07, US-08 |
| FR-21 | The system shall record the date and time each task was created, last updated and (when applicable) completed, and show them to the user. | AGREED (OQ-05) | US-06 |
| FR-22 | The system shall require users to sign in and shall restrict each user to viewing and changing only the tasks they created. | AGREED (OQ-01, OQ-03) | US-10 |
| FR-23 | The system shall present tasks most recently created first. | AGREED (OQ-18) | US-06 |
| FR-24 | The system shall give the user clear feedback when a create, update or delete action succeeds or fails, including the reason for failure. | AGREED | US-01, US-02, US-03 |

---

## 5. Non-Functional Requirements (business level)

These describe expectations, not technology choices. Targets were AGREED at sign-off (OQ-20) unless noted.

| ID | Category | Requirement |
|---|---|---|
| NFR-01 | Usability | A first-time user shall be able to create, update and find a task without training or documentation. |
| NFR-02 | Usability | Priority and status values shall be displayed using consistent, clearly distinguishable labels throughout the system. |
| NFR-03 | Usability | Error messages shall be written in plain language and tell the user how to correct the problem. |
| NFR-04 | Responsiveness | Search and filter results shall appear within 2 seconds for a user with up to 10,000 tasks. |
| NFR-05 | Availability | The system shall be available 99.5% of each calendar month. |
| NFR-06 | Data integrity | A task that has been successfully saved shall not be lost or silently altered. |
| NFR-07 | Data integrity | When two changes are made to the same task at nearly the same time, no change shall be silently lost; the later saver is warned (OQ-14). |
| NFR-08 | Privacy / Security | Users shall not be able to see or change tasks they did not create. Task text is treated as private to its owner. |
| NFR-09 | Accessibility | The system shall meet WCAG 2.1 level AA. |
| NFR-10 | Scalability (business) | The system shall support up to 10,000 tasks per user. The total number of users is to be supplied before go-live; this does not block design. |
| NFR-11 | Recoverability | Business data shall be recoverable in the event of a system failure. The acceptable data-loss window is an operational target to be set before go-live; this does not block design. |
| NFR-12 | Compliance | Task data is kept until its owner deletes it. No additional regulatory obligations have been identified (OQ-22, OQ-23). |

---

## 6. User Stories

| ID | User story | Priority (MoSCoW, AGREED) | FRs |
|---|---|---|---|
| US-01 | **As a** user, **I want** to create a task with a title, optional description, priority and status, **so that** I can record work I need to do. | Must | FR-01–FR-06, FR-24 |
| US-02 | **As a** user, **I want** to update the details of an existing task, **so that** the task stays accurate as circumstances change. | Must | FR-09, FR-24 |
| US-03 | **As a** user, **I want** to delete a task I no longer need, **so that** my task list contains only relevant work. | Must | FR-12, FR-13, FR-24 |
| US-04 | **As a** user, **I want** to set and change a task's priority (LOW, MEDIUM, HIGH), **so that** I can focus on the most important work first. | Must | FR-04, FR-10 |
| US-05 | **As a** user, **I want** to move a task between TODO, IN_PROGRESS and COMPLETED, **so that** I can track progress on my work. | Must | FR-05, FR-11 |
| US-06 | **As a** user, **I want** to see a list of my tasks and open any task to see its full details, **so that** I have an overview of my work. | Must | FR-07, FR-08, FR-21, FR-23 |
| US-07 | **As a** user, **I want** to search tasks by text, **so that** I can quickly find a specific task. | Must | FR-14, FR-20 |
| US-08 | **As a** user, **I want** to filter tasks by status and/or priority, **so that** I can see only the tasks relevant to what I'm doing now. | Must | FR-15–FR-17, FR-20 |
| US-09 | **As a** user, **I want** to combine search with filters and clear them easily, **so that** I can narrow down results precisely and return to the full list. | Should | FR-18, FR-19 |
| US-10 | **As a** user, **I want** my tasks to be visible and editable only by me, **so that** my information remains private. | Must | FR-22 |

---

## 7. Acceptance Criteria

### US-01 – Create a task
| ID | Criterion |
|---|---|
| AC-01.1 | **Given** I am on the create-task screen, **when** I enter a valid title, choose priority HIGH and status TODO, and save, **then** the task is created with those values and appears in my task list. |
| AC-01.2 | **Given** I am creating a task, **when** I save without choosing a priority, **then** the task is created with priority MEDIUM (BR-07). |
| AC-01.3 | **Given** I am creating a task, **when** I save without choosing a status, **then** the task is created with status TODO (BR-08). |
| AC-01.4 | **Given** I am creating a task, **when** I leave the title empty or enter only spaces and save, **then** the task is not created and I see a message stating that a title is required. |
| AC-01.5 | **Given** I am creating a task, **when** I enter a title longer than 200 characters, or a description longer than 5,000 characters, and save, **then** the task is not created and I see a message stating the maximum length (BR-04). |
| AC-01.6 | **Given** I am creating a task, **when** I attempt to set a priority or status outside the allowed values, **then** the task is not created and I see a message listing the allowed values. |
| AC-01.7 | **Given** a task has been created, **when** I view its details, **then** I can see its creation date and time (BR-12). |
| AC-01.8 | **Given** I am creating a task, **when** I choose status COMPLETED and save, **then** the task is created as COMPLETED and its completion date and time is recorded (BR-09, BR-13). |
| AC-01.9 | **Given** I am creating a task, **when** I submit the same create action twice in quick succession, **then** only one task is created (BR-21). |

### US-02 – Update a task
| ID | Criterion |
|---|---|
| AC-02.1 | **Given** an existing task, **when** I change its title and/or description and save, **then** the new values are stored and shown, and the last-updated date and time is refreshed. |
| AC-02.2 | **Given** an existing task, **when** I clear the title and save, **then** the change is rejected and the original title is kept. |
| AC-02.3 | **Given** I am editing a task, **when** I cancel without saving, **then** no changes are stored. |
| AC-02.4 | **Given** a task has been deleted in another session, **when** I try to save changes to it, **then** I am told the task no longer exists and no task is created or changed. |
| AC-02.5 | **Given** the task has been changed in another session since I opened it, **when** I save my changes, **then** I am warned of the conflict and my change does not silently overwrite the other change (BR-15). |
| AC-02.6 | **Given** a task in status COMPLETED, **when** I edit its title or description, **then** the change is allowed (BR-11). |
| AC-02.7 | **Given** an existing task, **when** I save without changing anything, **then** no error is shown and the last-updated date and time is not changed (BR-12). |

### US-03 – Delete a task
| ID | Criterion |
|---|---|
| AC-03.1 | **Given** an existing task, **when** I choose to delete it, **then** I am asked to confirm the deletion. |
| AC-03.2 | **Given** I have been asked to confirm deletion, **when** I confirm, **then** the task is removed from my task list, search results and filter results, and I see a success message. |
| AC-03.3 | **Given** I have been asked to confirm deletion, **when** I cancel, **then** the task remains unchanged. |
| AC-03.4 | **Given** a task has already been deleted, **when** I try to delete it again, **then** I am told the task no longer exists. |
| AC-03.5 | **Given** a task has been deleted, **then** it cannot be recovered by the user, and the confirmation message states that deletion is permanent (BR-14). |

### US-04 – Priority
| ID | Criterion |
|---|---|
| AC-04.1 | **Given** an existing task with priority LOW, **when** I change the priority to HIGH and save, **then** the task shows priority HIGH. |
| AC-04.2 | **Given** I am setting priority, **when** I view the choices, **then** exactly LOW, MEDIUM and HIGH are offered. |
| AC-04.3 | **Given** a task, **then** it always has exactly one priority; it can never have no priority. |

### US-05 – Status
| ID | Criterion |
|---|---|
| AC-05.1 | **Given** a task in TODO, **when** I change its status to IN_PROGRESS, **then** the task shows IN_PROGRESS. |
| AC-05.2 | **Given** a task in IN_PROGRESS, **when** I change its status to COMPLETED, **then** the task shows COMPLETED and the completion date and time is recorded (BR-13). |
| AC-05.3 | **Given** a task in COMPLETED, **when** I change its status to TODO or IN_PROGRESS, **then** the change is allowed and the completion date and time is cleared (BR-10, BR-13). |
| AC-05.4 | **Given** a task in TODO, **when** I change its status directly to COMPLETED, **then** the change is allowed (BR-10). |
| AC-05.5 | **Given** I am setting status, **when** I view the choices, **then** exactly TODO, IN_PROGRESS and COMPLETED are offered. |

### US-06 – View tasks
| ID | Criterion |
|---|---|
| AC-06.1 | **Given** I have tasks, **when** I open my task list, **then** I see all my tasks in every status, including COMPLETED, each showing at least title, priority and status (BR-23). |
| AC-06.2 | **Given** I have no tasks, **when** I open my task list, **then** I see a message that there are no tasks and a way to create one. |
| AC-06.3 | **Given** I have tasks, **when** I open my task list, **then** the most recently created tasks appear first (BR-19). |
| AC-06.4 | **Given** a task in my list, **when** I open it, **then** I see all its attributes, including the created and last-updated dates and times, and the completed date and time if it has one. |
| AC-06.5 | **Given** I have up to 10,000 tasks, **when** I open, search or filter my list, **then** results appear within 2 seconds and the list remains usable (NFR-04). |

### US-07 – Search
| ID | Criterion |
|---|---|
| AC-07.1 | **Given** a task titled "Prepare quarterly report", **when** I search for "quarterly", **then** that task is included in the results. |
| AC-07.2 | **Given** a task titled "Prepare quarterly report", **when** I search for "QUARTERLY", **then** that task is included (search ignores upper/lower case) (BR-16). |
| AC-07.3 | **Given** a task whose description (not title) contains "invoice", **when** I search for "invoice", **then** that task is included (BR-16). |
| AC-07.4 | **Given** no task contains "zzzz", **when** I search for "zzzz", **then** I see a "no matching tasks" message. |
| AC-07.5 | **Given** I enter an empty search or only spaces, **when** I search, **then** all my tasks (subject to any active filters) are shown (BR-17). |
| AC-07.6 | **Given** a search term containing special characters (e.g. `%`, `*`, `"`, `&`), **when** I search, **then** the characters are treated as literal text and the search completes without error. |
| AC-07.7 | **Given** I search, **then** I only ever see my own tasks. |
| AC-07.8 | **Given** a task titled "Prepare quarterly report", **when** I search for "quarterly report", **then** the task is included; **and when** I search for "report quarterly", **then** it is not included (the search text is matched as one phrase) (BR-16). |
| AC-07.9 | **Given** a task titled "Café meeting", **when** I search for "cafe", **then** the task is not included (accents are not ignored) (BR-16). |
| AC-07.10 | **Given** I enter search text longer than 200 characters, **when** I search, **then** the search is not run and I see a message stating the maximum length (BR-22). |

### US-08 – Filter
| ID | Criterion |
|---|---|
| AC-08.1 | **Given** tasks in all three statuses, **when** I filter by status IN_PROGRESS, **then** only IN_PROGRESS tasks are shown. |
| AC-08.2 | **Given** tasks of all three priorities, **when** I filter by priority HIGH, **then** only HIGH tasks are shown. |
| AC-08.3 | **Given** tasks of mixed status and priority, **when** I filter by status TODO and priority HIGH, **then** only tasks that are both TODO and HIGH are shown. |
| AC-08.4 | **Given** tasks in all three statuses, **when** I filter by status TODO and IN_PROGRESS, **then** tasks in either of those statuses are shown (BR-18). |
| AC-08.5 | **Given** no task matches the selected filters, **when** I apply them, **then** I see a "no matching tasks" message and can clear the filters. |
| AC-08.6 | **Given** a filter is active, **when** I change a task so that it no longer matches (e.g. mark it COMPLETED while filtering on TODO), **then** the task drops out of the filtered view the next time the list refreshes (BR-24). |
| AC-08.7 | **Given** I have set search text or filters, **when** I leave and later return to the system, **then** the list opens with no search or filters applied (BR-24). |

### US-09 – Combine and clear
| ID | Criterion |
|---|---|
| AC-09.1 | **Given** tasks of mixed status and priority, **when** I search for "report" and filter by priority HIGH, **then** only HIGH-priority tasks matching "report" are shown. |
| AC-09.2 | **Given** search text and filters are active, **when** I choose "clear all", **then** the full task list is shown. |
| AC-09.3 | **Given** search text and filters are active, **then** the active criteria are clearly visible to me. |

### US-10 – Access control
| ID | Criterion |
|---|---|
| AC-10.1 | **Given** user A has created a task, **when** user B views their task list, searches or filters, **then** user A's task does not appear. |
| AC-10.2 | **Given** user B somehow obtains a reference to user A's task, **when** user B tries to view, update or delete it, **then** the action is refused and no information about the task is revealed. |
| AC-10.3 | **Given** I am not signed in, **when** I try to view or change any task, **then** I am asked to sign in and no task information is shown. |

---

## 8. Business Rules

| ID | Rule | Source |
|---|---|---|
| BR-01 | Every task must have exactly one priority, and it must be one of LOW, MEDIUM, HIGH. | GIVEN (values); "exactly one" AGREED |
| BR-02 | Every task must have exactly one status, and it must be one of TODO, IN_PROGRESS, COMPLETED. | GIVEN (values); "exactly one" AGREED |
| BR-03 | Every task must have a title that is not empty and not only whitespace. | AGREED (OQ-04) |
| BR-04 | Title maximum length is 200 characters; description maximum length is 5,000 characters. Any characters are allowed, including emoji and non-Latin scripts. | AGREED (OQ-04) |
| BR-05 | Leading and trailing spaces are removed from the title before saving. | AGREED |
| BR-06 | Task titles do not need to be unique; duplicate titles are allowed. | AGREED (OQ-04) |
| BR-07 | If no priority is given on creation, the task's priority defaults to MEDIUM. | AGREED (OQ-06) |
| BR-08 | If no status is given on creation, the task's status defaults to TODO. | AGREED (OQ-07) |
| BR-09 | A task may be created directly in IN_PROGRESS or COMPLETED. | AGREED (OQ-07) |
| BR-10 | Any status may change to any other status, including reopening a COMPLETED task. | AGREED (OQ-13) |
| BR-11 | COMPLETED tasks remain fully editable. | AGREED (OQ-12) |
| BR-12 | The system records the created date/time and last-updated date/time for every task; users cannot edit them. A save with no actual changes does not change the last-updated date/time. | AGREED (OQ-05); no-change rule AGREED (minimal default) |
| BR-13 | When a task becomes COMPLETED (on creation or by status change), the completion date/time is recorded; it is cleared if the task is reopened. | AGREED (OQ-05, OQ-13) |
| BR-14 | Deleting a task requires explicit user confirmation. Deletion is permanent and cannot be undone. No extra warning is given for IN_PROGRESS or HIGH-priority tasks. | Confirmation AGREED (OQ-15); permanence and no extra warning AGREED (minimal default) |
| BR-15 | A user's change must not silently overwrite a more recent change to the same task; the later saver is warned and can review before saving again. | AGREED (OQ-14) |
| BR-16 | Search matches the search text as one phrase, as a partial match anywhere in the title or description. It ignores upper/lower case but does not ignore accents. | Fields, partial match and case AGREED (OQ-16); phrase and accent handling AGREED (minimal default) |
| BR-17 | An empty search returns all tasks, subject to any active filters. | AGREED |
| BR-18 | Search and filters combine with AND logic across different criteria; multiple values within one filter combine with OR logic. Selecting all values of a filter is the same as no filter. | AGREED (OQ-17) |
| BR-19 | The task list is always ordered most recently created first; users cannot change the order in this release. | Order AGREED (OQ-18); no user sorting AGREED (minimal default) |
| BR-20 | A signed-in user can view, update and delete only the tasks they created. There is no sharing, assignment or administrator access. | AGREED (OQ-01, OQ-02, OQ-03) |
| BR-21 | Submitting the same create action twice in quick succession creates only one task. | AGREED (EC-05) |
| BR-22 | Search text is limited to 200 characters. | AGREED (minimal default, OQ-16) |
| BR-23 | COMPLETED tasks are shown in the task list by default, like any other status. | AGREED (minimal default, OQ-25) |
| BR-24 | The task list reflects changes when it refreshes or after the user's own actions. Search and filter selections are not remembered between visits. | AGREED (minimal default, OQ-19) |

---

## 9. Edge Cases

| ID | Area | Edge case | Expected behaviour / reference |
|---|---|---|---|
| EC-01 | Create | Title is empty or only whitespace. | Rejected (BR-03, AC-01.4). |
| EC-02 | Create | Title is exactly at, or one character over, the maximum length. | At limit: accepted; over: rejected (BR-04). |
| EC-03 | Create | Title contains emoji, non-Latin scripts, or special characters. | Accepted and displayed correctly (BR-04). |
| EC-04 | Create | Title or description contains text that looks like markup or script. | Stored and displayed as plain text; never interpreted. |
| EC-05 | Create | User submits the same create action twice quickly (double-click). | Only one task is created (BR-21, AC-01.9). |
| EC-06 | Create | Two tasks with identical titles. | Allowed (BR-06). |
| EC-07 | Create | A priority or status value that is not one of the allowed values. | Rejected with a message listing the allowed values (AC-01.6). Users choose from the fixed list. |
| EC-08 | Update | Update is saved with no actual changes. | No error; last-updated date/time unchanged (BR-12, AC-02.7). |
| EC-09 | Update | Task was deleted in another session while being edited. | Save rejected with "task no longer exists" (AC-02.4). |
| EC-10 | Update | The same task is edited in two sessions at the same time. | No silent overwrite; later saver warned (BR-15, AC-02.5). |
| EC-11 | Update | Editing a COMPLETED task. | Allowed (BR-11, AC-02.6). |
| EC-12 | Status | Status set to its current value (e.g. TODO → TODO). | No change; no error. |
| EC-13 | Status | TODO → COMPLETED directly, skipping IN_PROGRESS. | Allowed (BR-10, AC-05.4). |
| EC-14 | Status | COMPLETED → TODO / IN_PROGRESS (reopen). | Allowed; completion date/time cleared (BR-10, BR-13, AC-05.3). |
| EC-15 | Delete | Deleting a task that is already deleted. | "Task no longer exists" message (AC-03.4). |
| EC-16 | Delete | Deleting a task that is IN_PROGRESS or HIGH priority. | Same confirmation as any other task; no extra warning (BR-14). |
| EC-17 | Delete | User wants to undo a deletion. | Not possible; deletion is permanent and the confirmation says so (BR-14, AC-03.5). |
| EC-18 | Delete | Bulk deletion of many tasks. | Out of scope for this release (OQ-24). |
| EC-19 | Search | Empty or whitespace-only search. | Returns all tasks subject to filters (BR-17). |
| EC-20 | Search | Very long search text (over 200 characters). | Search not run; maximum-length message shown (BR-22, AC-07.10). |
| EC-21 | Search | Special/wildcard characters (`%`, `*`, `_`, `"`). | Treated as literal text (AC-07.6). |
| EC-22 | Search | Accented vs. unaccented characters ("cafe" vs. "café"). | Treated as different characters (BR-16, AC-07.9). |
| EC-23 | Search | Multi-word search ("quarterly report"). | Matched as one phrase (BR-16, AC-07.8). |
| EC-24 | Filter | All statuses / all priorities selected. | Same as no filter (BR-18). |
| EC-25 | Filter | No results for filter combination. | "No matching tasks" message with clear option (AC-08.5). |
| EC-26 | Filter | Task changes while a filter is active so it no longer matches. | Drops out on refresh (BR-24, AC-08.6). |
| EC-27 | List | User has zero tasks. | Empty-state message with create option (AC-06.2). |
| EC-28 | List | User has a very large number of tasks (up to 10,000). | Remains usable; results within 2 seconds (NFR-04, AC-06.5). How the list is broken up on screen is a design decision. |
| EC-29 | Access | User attempts to access another user's task. | Refused without revealing information (BR-20, AC-10.2). |
| EC-30 | Access | A user account is removed while it owns tasks. | Out of scope for this release; account removal is not provided (OQ-23). |

---

## 10. Open Questions – Resolution Log

All open questions were resolved at sign-off on 2026-12-18. The Product Owner instructed that the analyst's proposed defaults be used.

### 10.1 Resolved using the analyst's proposed default
| ID | Question (summary) | Resolution | Applied in |
|---|---|---|---|
| OQ-01 | Single- or multi-user? | Multi-user with sign-in; each user sees only their own tasks. | FR-22, BR-20, US-10, NFR-08 |
| OQ-03 | Assignment / sharing? | Not supported; only the creator can access a task. | A-03, BR-20, AC-10.1 |
| OQ-04 | Task attributes and limits? | Title required (max 200), description optional (max 5,000), any characters, duplicates allowed, title trimmed. | FR-02, FR-03, BR-03–BR-06 |
| OQ-05 | Record dates/times? | Created, last-updated and completed dates/times recorded, shown, not editable. | FR-21, BR-12, BR-13 |
| OQ-06 | Default priority? | MEDIUM. | FR-06, BR-07 |
| OQ-07 | Default/initial status? | Defaults to TODO; a task may also be created in IN_PROGRESS or COMPLETED. | FR-06, BR-08, BR-09 |
| OQ-12 | Editable attributes; edit COMPLETED tasks? | Title, description, priority and status are editable; COMPLETED tasks remain editable. | FR-09, BR-11 |
| OQ-13 | Allowed status transitions? | Any status to any other, including reopening. | FR-11, BR-10 |
| OQ-14 | Concurrent edits? | No silent overwrite; the later saver is warned. | NFR-07, BR-15 |
| OQ-15 (part) | Confirmation before delete? | Required. | FR-13, BR-14 |
| OQ-16 (part) | Search fields and matching? | Title and description; partial match; upper/lower case ignored. | FR-14, BR-16 |
| OQ-17 | Multi-select and combining? | Multi-select allowed; AND across criteria, OR within one filter. | FR-15–FR-18, BR-18 |
| OQ-18 (part) | Default order? | Most recently created first. | FR-23, BR-19 |
| OQ-20 (part) | Volumes, response time, availability, accessibility? | 10,000 tasks per user; results within 2 seconds; 99.5% monthly availability; WCAG 2.1 AA. | NFR-04, NFR-05, NFR-09, NFR-10 |

### 10.2 Resolved using the minimal default (no analyst proposal existed)
These are the simplest options consistent with the brief. They are the most likely candidates for change if the Product Owner revisits scope.

| ID | Question (summary) | Resolution | Applied in |
|---|---|---|---|
| OQ-02 | Administrator or other roles? | None in this release. | A-02, BR-20 |
| OQ-08 | Due dates? | Out of scope. | 1.4 |
| OQ-09 | Reminders / notifications? | Out of scope. | 1.4 |
| OQ-10 | Projects, tags, sub-tasks? | Out of scope. | 1.4 |
| OQ-11 | Comments / attachments? | Out of scope. | 1.4 |
| OQ-15 (rest) | Permanent or recoverable delete? Extra warnings? Archive? | Permanent; no extra warnings; no archive. | FR-12, BR-14, AC-03.5, EC-16, EC-17 |
| OQ-16 (rest) | Accents, multi-word, max search length? | Accents not ignored; search text matched as one phrase; max 200 characters. | BR-16, BR-22, AC-07.8–AC-07.10 |
| OQ-18 (rest) | User-selectable sorting? | Not in this release. | BR-19 |
| OQ-19 | Pagination, live updates, remembered selections? | No business rule on pagination (must stay usable per NFR-04); list updates on refresh or after the user's own actions; selections not remembered. | BR-24, AC-08.6, AC-08.7, EC-28 |
| OQ-21 | Change history? | Not required beyond the recorded dates/times. | 1.4 |
| OQ-22 | Sensitive data / regulatory obligations? | Task text treated as private to its owner; no further obligations identified. | NFR-08, NFR-12 |
| OQ-23 | Retention; account removal? | Tasks kept until their owner deletes them; account removal out of scope. | NFR-12, EC-30 |
| OQ-24 | Bulk actions, import/export, reporting? | Out of scope. | 1.4, EC-18 |
| OQ-25 | Show COMPLETED tasks by default? | Yes, shown like any other status. | BR-23, AC-06.1 |

### 10.3 Items to supply before go-live (do not block design)
| Item | Owner |
|---|---|
| Total expected number of users (NFR-10). | Product Owner |
| Acceptable data-loss window after a system failure (NFR-11). | Operations |

---

*End of document.*
