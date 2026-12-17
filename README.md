# MistakeMap

**Studio1 Buildathon 2026 · PS-03: Adaptive Tutoring from Past Mistakes**

> Every wrong answer becomes a future teaching decision.

MistakeMap is an adaptive tutor for students preparing for JEE Advanced, ISI B.Stat,
and similar exams. It remembers the misconception behind a wrong answer, recalls
that misconception in a later session, selects targeted practice, and retires the
misconception after repeated evidence of mastery.

This repository covers the Batch 1 foundation, the Batch 2 student-attempt
vertical slice, server-side Geniffy persistence and recall for confirmed
misconceptions, deterministic memory-informed adaptive question selection, the
React/Vite student tutoring demo, the Batch 6 reliable local sync-status/retry
mechanism for Geniffy memory writes, Batch 7 deterministic mastery transitions from
distinct qualifying correct attempts, the Batch 8 student-facing mastery
progress card in the React workspace, the Batch 9 demo-hardening fixes and local
presentation runbook, the Batch 10 read-only teacher misconception analytics
dashboard and API, and the Batch 11 shared-syllabus context signal for adaptive
practice. A confirmed misconception is authoritative in the local database; writes
to Geniffy are tracked with a persisted status and bounded retries, and an
authenticated student can request a bounded memory briefing for their own derived
Geniffy space. Teacher analytics aggregate persisted confirmed records only; memory
corrections remain deferred. Shared syllabus context uses a separate fixed public
Geniffy space and a local deterministic projection of the seeded curriculum, never
student data. Live Geniffy calls have not been verified; tests use a mocked
`GeniffyClient`.

## Batch 2 student workflow

1. Establish a demo session with a seeded synthetic username.
2. List active curated questions.
3. Submit an answer with reasoning, confidence, and time taken.
4. Receive deterministic correctness and, for an incorrect answer, a proposed
   misconception.
5. Confirm the proposed misconception or correct it to a different catalog key.
6. Retrieve the attempt again to see the preserved proposal and confirmation.

## Stack

- **Backend:** Java 21 target, Spring Boot 4.2, Spring MVC, Spring Data JPA
- **Database:** PostgreSQL with Flyway migrations
- **Validation:** Jakarta Bean Validation (configured for later batches)
- **Frontend:** React JS + Vite
- **Memory:** Geniffy REST API from server-side Java only
- **Tests:** JUnit 5, Spring Test, MockRestServiceServer, Testcontainers

React never talks to Geniffy. Geniffy integration lives in server-side Java and
stays behind the backend. No API key is exposed to React, and the test suite uses
mocked Geniffy calls only.

## Prerequisites

- JDK 21 or later (the build compiles with `--release 21`)
- Maven 3.9+
- Node.js 20+ and npm
- Docker with Docker Compose

The project targets Java 21 as an LTS baseline. It was built and run with
OpenJDK 27 installed locally, using the Maven compiler release setting of 21.

## Environment

Copy `.env.example` to `.env` only if you want local overrides. Actual `.env` files
are ignored by Git. Never commit real credentials.

```bash
cp .env.example .env
```

The Spring Boot app reads environment variables directly. The defaults in
`backend/src/main/resources/application.yml` match `compose.yaml` for local use.

Important variables:

```text
SERVER_PORT=8080
DB_URL=jdbc:postgresql://localhost:5433/mistakemap
DB_USERNAME=mistakemap
DB_PASSWORD=mistakemap
GENIFFY_BASE_URL=https://api.geniffy.com
GENIFFY_API_KEY=
GENIFFY_TIMEOUT_SECONDS=10
GENIFFY_SYNC_SCHEDULER_ENABLED=true
GENIFFY_SYNC_INTERVAL_MS=30000
GENIFFY_SYNC_INITIAL_DELAY_MS=30000
VITE_API_PROXY_TARGET=http://localhost:8080
```

`GENIFFY_API_KEY` is server-side only. Do not expose it to React or commit it.
The sync scheduler variables are optional; their defaults are shown above.

## Run PostgreSQL

```bash
docker compose up -d postgres
docker compose ps
```

The development database is exposed on port `5433` to avoid collisions with a
local PostgreSQL on `5432`.

To stop it:

```bash
docker compose down
```

To remove the local development volume as well (only when you intentionally want
to reset the local test database):

```bash
docker compose down -v
```

## Run the backend

```bash
cd backend
mvn spring-boot:run
```

Flyway migrations run automatically on startup. On a fresh database, the backend
creates `misconception_catalog`, `question`, `question_misconception`, `app_user`,
`attempt`, `student_misconception`, `mastery_event`, and `geniffy_memory_sync`,
then seeds 8 misconceptions, 8 curated questions, 2 synthetic demo student accounts,
and the Batch 10 synthetic demo teacher account. `V5__geniffy_memory_sync.sql` is
forward-only and backfills existing `CONFIRMED` rows into the sync table as `PENDING`
without removing existing data. `V6__mastery_progress.sql` is also forward-only: it
extends `mastery_event` with `MASTERED` transitions, replaces the global per-attempt
uniqueness with partial unique indexes, and backfills existing two-attempt mastery
states without deleting any `CONFIRMED` event. `V7__teacher_demo_identity.sql` is
forward-only: it adds the `app_user.role` column with a `STUDENT` default and check
constraint, preserves existing accounts as students, and seeds `demo_teacher` with
role `TEACHER`.

Health checks:

```bash
curl http://localhost:8080/api/health
curl http://localhost:8080/actuator/health
```

Expected `/api/health` response:

```json
{
  "status": "ok",
  "service": "mistakemap-backend",
  "time": "..."
}
```

## Batch 2 API

All `/api/v1/questions` and `/api/v1/attempts` endpoints require a demo session.
`/api/health`, `/actuator/health`, and the demo auth endpoints are public.

### Demo identity

Seeded synthetic usernames are `demo_student_1`, `demo_student_2`, and (for Batch 10
teacher analytics) `demo_teacher`. Demo login uses only a username in an `HttpSession`
cookie; there are no passwords and this is not production-grade authentication. The
server derives both the user and role from the session and `app_user` row, and ignores
any client-supplied `studentId` or role. Auth responses include the server-derived
`role` (`STUDENT` or `TEACHER`).

```text
POST /api/v1/auth/demo-login    {"username":"demo_student_1"}
GET  /api/v1/auth/me
POST /api/v1/auth/demo-logout
```

### Questions

```text
GET /api/v1/questions?exam=&topic=&limit=
```

- `limit` defaults to `10` and must be between `1` and `50`.
- `exam` and `topic` filters are case-insensitive when supplied.
- Responses contain `id`, `prompt`, `exam`, `topic`, `subtopic`, `difficulty`, and
  `answerType`. Correct answers and explanations are never returned.
- The current schema has no question-choices column, so choices are not returned.

### Submit an attempt

```http
POST /api/v1/attempts
Idempotency-Key: attempt-001
Content-Type: application/json
```

```json
{
  "questionId": 1,
  "answer": "5/6",
  "reasoning": "I converted both fractions to sixths.",
  "confidence": 4,
  "timeTakenSeconds": 42
}
```

Validation rules: `questionId` is required, `answer` and `reasoning` are non-blank,
`confidence` is `1`-`5`, and `timeTakenSeconds` is non-negative.

- Exact answers are graded deterministically after trimming, collapsing whitespace,
  uppercasing, and removing spaces around `/`.
- A first submission returns `201 Created`; replaying the same student,
  `Idempotency-Key`, and payload returns `200 OK` with the original attempt.
- Reusing an `Idempotency-Key` with a different payload returns `409 Conflict`.
  If the header is omitted, the server generates a key.
- Wrong answers receive a `PROPOSED` misconception from the provider-neutral
  `MisconceptionAnalyzer`; the Batch 2 implementation proposes the question's
  primary misconception. Correct answers have `analysis: null`.

### Confirm or correct analysis

```text
POST /api/v1/attempts/{attemptId}/confirm-analysis
GET  /api/v1/attempts/{attemptId}
```

```json
{
  "confirmedMisconceptionKey": "arithmetic.common_denominator_error"
}
```

The same key confirms the proposal; a different catalog key corrects it. The original
proposed key is preserved separately from the confirmed key. Confirmation stores the
`CONFIRMED` mastery event and the earliest confirmation timestamp anchors Batch 7
mastery progression (see [Batch 7 mastery transitions](#batch-7-mastery-transitions)).
Repeating the same confirmation is idempotent and does not reset mastery progress;
changing an already-confirmed analysis returns `409`.

Status summary:

- `401 Unauthorized` — no demo session or unknown demo username
- `403 Forbidden` — attempt belongs to another student
- `404 Not Found` — unknown/inactive question or unknown attempt
- `400 Bad Request` — validation errors, invalid limit/key, or unknown misconception
- `409 Conflict` — idempotency payload mismatch, no proposal to confirm, or conflicting
  re-confirmation

### Example session

```bash
COOKIE_JAR=/tmp/mistakemap-cookie.txt

curl -s -c "$COOKIE_JAR" -H 'Content-Type: application/json' \
  -d '{"username":"demo_student_1"}' \
  http://localhost:8080/api/v1/auth/demo-login

curl -s -b "$COOKIE_JAR" \
  'http://localhost:8080/api/v1/questions?topic=Arithmetic&limit=5'

curl -s -b "$COOKIE_JAR" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: attempt-001' \
  -d '{"questionId":1,"answer":"2/5","reasoning":"I added denominators.","confidence":3,"timeTakenSeconds":30}' \
  http://localhost:8080/api/v1/attempts

curl -s -b "$COOKIE_JAR" -H 'Content-Type: application/json' \
  -d '{"confirmedMisconceptionKey":"arithmetic.denominator_addition"}' \
  http://localhost:8080/api/v1/attempts/1/confirm-analysis
```

Use a real attempt ID from the submission response and the actual question ID returned
by the listing endpoint when trying this locally.

## Batch 3 Geniffy persistence and recall

### Confirmed misconception write

The confirmation endpoint remains:

```text
POST /api/v1/attempts/{attemptId}/confirm-analysis
```

When confirmation successfully commits, `AttemptService` stores a persisted
`geniffy_memory_sync` row in the same local transaction and registers an after-commit
callback that calls `GeniffyMemoryService`. The service:

- loads the confirmed misconception, attempt, question, and catalog entry by local ID;
- writes only `CONFIRMED` records from incorrect attempts;
- uses a server-derived space `student_<internal AppUser id>` via `GeniffySpaceResolver`;
- sends a deterministic `external_id`: `confirmed-misconception-<studentMisconceptionId>`;
- includes question/catalog context without username, session data, reasoning, or API keys;
- updates sync state in a separate transaction and catches provider failures so a
  committed local confirmation is never rolled back.

Repeating the same confirmation is idempotent for the local confirmation. It does not
call Geniffy again when the sync row is `SYNCED` or has exhausted its bounded attempts;
if a previous attempt failed and attempts remain, it triggers another attempt using
the same deterministic `external_id`. See [Batch 6](#batch-6-reliable-geniffy-memory-synchronization)
for the persistent retry mechanism and provider-contract limitations.

### Recall endpoint

```text
GET /api/v1/memory/briefing
```

Requires a demo session; the space is resolved only from the session student and any
client-supplied `space` or `studentId` parameters are ignored. The backend calls
`GeniffyClient.briefing(...)` with a fixed cue, project `mistakemap`, and a
2000-character budget. The response is:

```json
{
  "briefing": "Recall text...",
  "memories": [
    {
      "text": "Student added denominators.",
      "kind": "detail",
      "status": "current"
    }
  ]
}
```

Only the first 10 memories are returned. Blank or null memory text and null list
entries are omitted. Geniffy memory IDs, space names, student IDs, and credentials are
not included. Missing Geniffy configuration or upstream failures return `503 Service
Unavailable` with the generic message `Memory recall is currently unavailable`.

## Batch 6 reliable Geniffy memory synchronization

The local database remains the source of truth for confirmed misconceptions. The
Geniffy write is an outbox-style side effect tracked in `geniffy_memory_sync`:

- **Atomic registration:** the same local transaction that marks a misconception
  `CONFIRMED` and writes its mastery event inserts a `geniffy_memory_sync` row with
  `status = PENDING`, `attempt_count = 0`. Unconfirmed proposals and correct attempts
  never create sync rows or call Geniffy.
- **Delivery:** the after-commit callback calls `GeniffyMemoryService` in a new
  transaction (`REQUIRES_NEW`) with a row lock. Success sets `SYNCED` and records
  `last_success_at`; failure leaves the local confirmation committed and updates
  `last_attempt_at`, `attempt_count`, `last_error_code`, and status.
- **Bounded retries:** failures remain `PENDING` up to 5 attempts total, then become
  `FAILED`. No automatic call is made after exhaustion. Repeated identical
  confirmation triggers a retry only while attempts remain and the row is not
  `SYNCED`; every attempt reuses `confirmed-misconception-<studentMisconceptionId>`.
- **Scheduled recovery:** `GeniffyMemorySyncScheduler` retries up to 25 `PENDING` rows
  per run after an initial 30-second delay and every 30 seconds thereafter. Configure
  with `GENIFFY_SYNC_SCHEDULER_ENABLED` (default `true`), `GENIFFY_SYNC_INTERVAL_MS`
  (default `30000`), and `GENIFFY_SYNC_INITIAL_DELAY_MS` (default `30000`). Tests
  disable scheduling and invoke retry paths deterministically.
- **Safe diagnostics:** `last_error_code` stores only coarse codes such as
  `HTTP_503`, `PROVIDER_UNAVAILABLE`, or `INVALID_LOCAL_STATE`. Logs never contain
  credentials, provider response bodies, memory text, student identifiers, or space
  names.
- **No API/UI expansion:** sync status is currently observable in the database, not
  through a new endpoint or the student UI. The existing memory panel continues to
  report `503` recall unavailability honestly.

`V5__geniffy_memory_sync.sql` creates the table and index and backfills existing
`CONFIRMED` misconceptions as `PENDING` while preserving all rows. Re-submitting an
already-synced pre-migration confirmation will reuse the same `external_id`; whether
Geniffy deduplicates it is not verified.

### Provider-contract limitations

The adapter is built only from the documented contract in this repository and mocked
tests. No live Geniffy request has been made. The provider deduplication/upsert
semantics for `external_id` are unknown, so these retries do not claim exactly-once
persistence; a provider that does not deduplicate could create multiple logical
memories with the same external ID. The adapter has no create/resolve space endpoint
and relies on the per-request `X-Geniffy-Space` header; whether Geniffy
auto-provisions a space on first write is unknown. The returned source ID is not
persisted or linked to a learned memory ID, and memory corrections remain out of
scope.

## Batch 4 adaptive question selection

```text
GET /api/v1/questions/adaptive?exam=&topic=&limit=
```

Requires a demo session. The endpoint accepts the same optional case-insensitive
`exam` and `topic` filters as `GET /api/v1/questions`, with `limit` defaulting to 10
and required to be between 1 and 50. It returns the same `QuestionSummary` list
(`id`, `prompt`, `exam`, `topic`, `subtopic`, `difficulty`, `answerType`) and never
includes correct answers, explanations, briefing text, raw memory text, Geniffy space
names, or internal student IDs.

### Selection and ranking rules

1. The student is resolved only from the demo session; client-supplied student or
   space parameters are ignored. The Geniffy space is derived server-side as
   `student_<internal AppUser id>`.
2. Active questions are loaded with the requested exam/topic filters, ordered by
   `id`, excluding questions the student has already answered correctly.
3. Only locally persisted `CONFIRMED` misconceptions are used as the source of truth;
   `PROPOSED` records are ignored even if recalled memory mentions them. Catalog
   labels, descriptions, and the originating question's topic/subtopic provide
   deterministic matching terms.
4. Memory is recalled through the existing `GeniffyClient.briefing(...)` call with the
   same fixed cue/project/2000-character budget. There is no LLM dependency.
5. Recalled free text is matched conservatively against confirmed signals using exact
   misconception-key substrings, normalized misconception-label phrases, key/label
   token overlap, at least two description/topic/subtopic token overlaps, or a
   topic/subtopic phrase match.
6. Ranking is transparent and reproducible:
   - score `2`: the question's primary or linked misconception key matches a recalled
     confirmed misconception;
   - score `1`: the question has the same topic or subtopic as the originating
     question for a matched confirmed misconception;
   - score `0`: unrelated eligible question.
7. Ties are broken by question `id` ascending. Duplicate IDs are removed, and the
   limit is applied after ranking.

### Fallback behavior

If Geniffy is unconfigured, throws an upstream error, returns empty memory, or returns
memory that cannot be matched to the student's locally confirmed misconceptions, the
adaptive endpoint still returns `200 OK` with eligible questions in ordinary `id`
order (after excluding correctly answered questions). Geniffy exception details and
internal identifiers are not leaked. The separate `/api/v1/memory/briefing` endpoint
keeps its existing `503` behavior when recall fails. `GET /api/v1/questions` retains
its existing unfiltered-by-attempt listing behavior.

### Limitations

- Geniffy memory DTOs expose only free `text`, `kind`, and `status`; no memory labels
  or misconception-key metadata are available at recall time, so ranking uses
  text matching against locally confirmed catalog records.
- Free-text matching is heuristic: synonyms, heavily paraphrased memory, or very
  broad shared words can miss or over-match. It never invents keys or calls an LLM.
- Only memories returned by the existing briefing call are considered; cursor
  pagination and individual memory retrieval remain unimplemented.
- Selecting a question never changes mastery state; mastery transitions are evaluated
  only in Batch 7 when correct attempts are submitted. Teacher analytics were added
  separately as a read-only Batch 10 feature.

### Example adaptive demo sequence

Use synthetic demo data; tests mock Geniffy rather than calling the live service.

```bash
COOKIE_JAR=/tmp/mistakemap-adaptive-cookie.txt

curl -s -c "$COOKIE_JAR" -H 'Content-Type: application/json' \
  -d '{"username":"demo_student_1"}' \
  http://localhost:8080/api/v1/auth/demo-login

# Submit an incorrect probability attempt, then confirm the proposed misconception.
curl -s -b "$COOKIE_JAR" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: adaptive-demo-1' \
  -d '{"questionId":5,"answer":"1/3","reasoning":"I guessed.","confidence":3,"timeTakenSeconds":30}' \
  http://localhost:8080/api/v1/attempts

curl -s -b "$COOKIE_JAR" -H 'Content-Type: application/json' \
  -d '{"confirmedMisconceptionKey":"probability.missing_case"}' \
  http://localhost:8080/api/v1/attempts/1/confirm-analysis

# Seed question ID 5 is the probability question; use the ID returned above.
curl -s -b "$COOKIE_JAR" \
  'http://localhost:8080/api/v1/questions/adaptive?limit=3'
```

When Geniffy is configured locally and the confirmed memory is recalled, the
probability question ranks ahead of unrelated questions for that student; after a
fresh process with mocked/empty memory, the endpoint falls back to ordinary ID order.
A live cross-session Geniffy demo has not been verified.

## Batch 7 mastery transitions

Mastery is evaluated deterministically only for locally `CONFIRMED` misconceptions;
there is no LLM or Geniffy dependency, and memory recall or a single correct answer
never marks a misconception mastered. Existing endpoints and DTOs are reused: the
`analysis` object returned by `POST /api/v1/attempts/{id}/confirm-analysis` and
`GET /api/v1/attempts/{id}` includes `masteryStatus`, `qualifyingAttemptCount`, and
`masteredAt`. No internal student IDs, usernames, reasoning, or memory text are added
to responses.

### Exact mastery rule

For each `(student, confirmed misconception key)` pair:

1. Only local `student_misconception` rows in state `CONFIRMED` are evaluated;
   `PROPOSED` rows are ignored.
2. A **qualifying attempt** must belong to the authenticated student, be `correct`,
   have been submitted strictly after (`submitted_at > confirmed_at`) the earliest
   confirmation timestamp for that student and confirmed key, and target that
   confirmed key through an existing `question_misconception` mapping. If the same
   misconception is confirmed more than once, the earliest confirmation timestamp is
   used, so duplicate confirmations never reset progress.
3. Two **distinct** qualifying attempt IDs (`COUNT(DISTINCT attempt.id)`) are
   required. Replaying the same attempt or reusing an `Idempotency-Key` with the same
   payload returns the original attempt and cannot count twice. Wrong answers,
   questions not mapped to the confirmed key, attempts submitted before or at
   confirmation, and attempts by another student do not count.
4. Misconceptions are evaluated independently. One qualifying attempt can support two
   different confirmed keys when its question maps to both keys.
5. Status is `IN_PROGRESS` after zero or one qualifying attempt and `MASTERED` once
   the second distinct qualifying attempt commits. Additional correct attempts increase
   `qualifyingAttemptCount` but never create another transition. `masteredAt` is the
   `created_at`/submission time of the second qualifying attempt. For a proposal-only
   analysis, `masteryStatus` and `masteredAt` are `null` and the count is `0`.

### Evidence source and schema decision

Mastery evidence is derived from persisted `attempt`, `question_misconception`, and
`student_misconception` rows; no external recall is consulted and no new endpoint or
table was added. Because the existing `mastery_event` table constrained
`event_type` to `CONFIRMED` and made `attempt_id` globally unique, the forward-only
`V6__mastery_progress.sql` migration was added. It:

- allows `event_type` values `CONFIRMED` and `MASTERED`;
- replaces global `attempt_id` uniqueness with a partial unique index
  `uq_mastery_event_confirmed_attempt` (`attempt_id WHERE event_type = 'CONFIRMED'`);
- adds partial unique index
  `uq_mastery_event_mastered_student_misconception`
  (`student_id, misconception_key WHERE event_type = 'MASTERED'`), allowing one
  final transition per student and confirmed misconception while letting one
  qualifying attempt back transitions for multiple misconceptions;
- backfills one `MASTERED` event for each student/key already having two or more
  qualifying attempts, anchored to the second attempt ordered by
  `(submitted_at, attempt_id)` and preserving every existing `CONFIRMED` row.

Runtime evaluation occurs in the same transaction as the new correct attempt:
`AttemptService.submitAttempt` locks that student's `app_user` row with a pessimistic
`SELECT ... FOR UPDATE`, flushes the attempt, then `MasteryService` evaluates target
confirmed keys and saves a `MASTERED` event anchored to the second qualifying attempt
ordered by `(submitted_at, id)`. The student row lock serializes that student's
submissions and confirmations, while `uq_attempt_student_idempotency` plus the
partial unique indexes prevent duplicate attempts or duplicate transitions under
concurrent requests. A rollback of the attempt also rolls back its transition.

### Limitations

- Mastery state is exposed through the existing attempt analysis DTO and rendered by
  the Batch 8 student-facing mastery progress card; read-only teacher analytics are
  provided by Batch 10.
- Mastery never decays and there is no unmaster/relapse rule.
- Attempt timestamps use server time, and equality with the confirmation timestamp
  does not qualify because the rule is strictly after confirmation.
- Rating/ranking remains unchanged; mastery does not feed back into adaptive question
  ordering beyond the existing correctness exclusion.

## Batch 8 student-facing mastery progress

The React student workspace includes a compact, responsive **Mastery progress** card
in its side column. It uses only backend-reported data from the existing attempt
analysis payload; no backend logic, migration, endpoint, framework, or dependency
was added.

### Displayed data and source

- The card shows the confirmed misconception label, a `Question #...` context tag,
  the backend `masteryStatus` (`In progress` or `Mastered`), and the authoritative
  `qualifyingAttemptCount` against the 2-attempt goal (for example
  `1/2 qualifying correct attempts`). When mastered, it displays `Mastered` and the
  backend `masteredAt` timestamp when present.
- The progress bar uses `role="progressbar"` with explicit min/max/current values and
  accessible text, and status/error updates use semantic status/alert markup. The
  existing focus-visible styles apply to the retry button.
- Missing or non-integer progress counts are never shown as zero. If a response
  lacks mastery fields, the card says progress details are unavailable; unknown
  status is never presented as mastered. Memory recall text is never used to infer
  mastery.

### Availability and refresh flow

- For a wrong answer, `POST /api/v1/attempts` returns a `PROPOSED` analysis with
  `masteryStatus: null`, `qualifyingAttemptCount: 0`, and no mastery transition; the
  card keeps showing its guidance until a confirmation occurs.
- `POST /api/v1/attempts/{id}/confirm-analysis` returns the confirmed analysis with
  `masteryStatus`, `qualifyingAttemptCount`, and `masteredAt`, so confirming a
  misconception immediately focuses the card and displays the real backend progress
  (normally `0/2`).
- Correct-answer submissions return `analysis: null`, so after a correct attempt is
  submitted, the workspace refreshes the focused confirmed attempt through the
  existing `GET /api/v1/attempts/{id}` endpoint. The mastery transition commits in
  the same transaction as the attempt, so the refreshed analysis reflects the new
  count or `Mastered` state. Refresh failures keep the last confirmed response visible
  and offer a keyboard-accessible retry button; `401` responses use the existing
  session-expired path.
- Selecting a confirmed attempt in Recent activity also focuses that attempt from its
  existing `GET /api/v1/attempts/{id}` response.

- Selecting a recent attempt clears the previous mastery focus while loading; a
  confirmed attempt focuses its backend progress, while a proposed or correct attempt
  leaves the card without stale progress from a different attempt. Out-of-order
  recent attempt responses cannot overwrite the latest selection or mastery focus.

### Limitations

- The current API has no student-wide list of confirmed misconceptions, so the card
  tracks one focused confirmed attempt (the most recently confirmed or selected one
  in this browser session). Progress for other confirmed misconceptions is viewed by
  selecting their recent confirmed attempt. After a full reload or logout, session
  state clears until a new confirmation or recent-attempt selection occurs.
- Mastery remains non-decaying, and mastery progress does not alter adaptive ranking
  beyond excluding already-correct questions.

## Batch 9 demo runbook

This runbook uses the existing seeded demo accounts, local PostgreSQL volume, and
existing endpoints. It does not require or verify live Geniffy behavior. The backend
workflow is covered by automated tests; browser interactions were built and checked
with the frontend build, not a manual browser end-to-end run.

### Safe local startup

1. Start PostgreSQL without removing the existing data volume:

   ```bash
   docker compose up -d postgres
   docker compose ps
   ```

2. For an offline presentation, leave `GENIFFY_API_KEY` blank (the default in
   `.env.example`). With a blank key, no provider HTTP request is attempted:
   confirmation remains local and authoritative, memory recall returns `503`, and
   adaptive selection falls back to ordinary question ID order. If a key is
   configured, confirmation and recall may attempt live provider calls; live Geniffy
   behavior has not been verified.
3. Start the backend in one terminal:

   ```bash
   cd backend
   mvn spring-boot:run
   ```

   Flyway applies all seven existing migrations automatically. In another terminal,
   confirm health:

   ```bash
   curl http://localhost:8080/api/health
   ```

   Do not reset the database for the demo.
4. In a second terminal, start the frontend and open `http://localhost:5173`:

   ```bash
   cd frontend
   npm install
   npm run dev
   ```

### Demo accounts and persisted state

- Sign in through the dropdown with `demo_student_1` or `demo_student_2` (both are
  seeded synthetic student accounts; there are no passwords), or choose `demo_teacher`
  for the read-only Batch 10 analytics dashboard. The browser session is an
  in-memory backend `HttpSession` cookie; reloading the page restores the session
  while it is valid, and logging out or restarting the backend ends it.
- Attempts, confirmations, mastery events, and Geniffy sync rows persist in the
  `mistakemap-postgres-data` volume across runs. The full mastery walkthrough below
  assumes a demo account that has not already answered both seeded Arithmetic
  questions correctly, because correctly answered questions are excluded from that
  student's adaptive list. If one account has prior state, try the other seeded
  account. Do not delete the volume during a demo.

### Walkthrough: confirmation, memory, adaptive refresh, and mastery

The seed maps both Arithmetic questions (`What is 1/2 + 1/3?` with answer `5/6`,
and `What is 1/4 + 1/6?` with answer `5/12`) to the confirmed misconception key
`arithmetic.denominator_addition`. The wrong-answer analyzer proposes
`Denominator addition` for either question. Question IDs and adaptive order are not
guaranteed across persisted state.

1. Sign in with a demo account and, under **Adaptive practice**, set Topic to
   `Arithmetic`, Exam to `JEE_ADVANCED`, and Limit to `5`, then click **Load
   adaptive set**. Both seeded Arithmetic questions should be eligible unless the
   account already answered one correctly.
2. Submit an incorrect answer on the displayed Arithmetic question: `2/5` for
   `What is 1/2 + 1/3?` or `2/10` for `What is 1/4 + 1/6?`, with reasoning such as
   "I added numerators and denominators." The result should show **Incorrect** and a
   **Proposed misconception** card for **Denominator addition**. An unconfirmed
   proposal does not display mastery progress.
3. Click **Confirm this misconception**. The result updates to confirmed, and the
   **Mastery progress** card focuses the confirmed misconception. For a first
   confirmation with no qualifying correct attempts after it, the backend returns
   `masteryStatus: IN_PROGRESS` and `qualifyingAttemptCount: 0` (UI: `0/2 qualifying
   correct attempts`). If that student/key already has persisted history, the
   earliest confirmation timestamp anchors a possibly higher authoritative count or
   `MASTERED` state; never assume `0/2` on a reused account. Repeating the same
   confirmation is idempotent and does not reset progress.
4. Click **Recall memory**. If Geniffy is configured and reachable, the panel may show
   a briefing/memories returned by the backend (live behavior is unverified). If
   Geniffy is unconfigured or unavailable, `GET /api/v1/memory/briefing` returns
   `503` and the panel shows **Memory recall is temporarily unavailable**, while
   local confirmation, adaptive practice, and mastery keep working. The UI does not
   claim memory was saved; sync retries (up to 5 attempts) and sync status are
   backend-only.
5. Click **Load adaptive set** again to refresh the eligible question list while
   preserving the selected filters. With a blank/unavailable Geniffy key, or when
   recalled text does not match a confirmed signal, the endpoint returns ordinary ID
   order as its fallback. When Geniffy recall returns matching text for the confirmed
   misconception, matching questions are ranked first; do not promise a particular
   order without that dependency.
6. Submit the correct answer for the currently displayed Arithmetic question (`5/6`
   or `5/12`). Correct submissions return `analysis: null`, so the UI refreshes the
   focused confirmed attempt through `GET /api/v1/attempts/{id}`. Expected backend
   result after the first distinct qualifying correct attempt: `masteryStatus:
   IN_PROGRESS`, `qualifyingAttemptCount: 1`, `masteredAt: null`; the UI card shows
   `1/2 qualifying correct attempts`.
7. Click **Start next adaptive question** to reach the other eligible Arithmetic
   question (the correctly answered question is now excluded) and submit its correct
   answer. Expected backend result after the second distinct qualifying correct
   attempt: `masteryStatus: MASTERED`, `qualifyingAttemptCount: 2`, and a non-null
   `masteredAt` equal to the second attempt's submission time; the UI shows
   **Mastered** with the count and timestamp. Additional correct attempts do not
   create another mastery transition. With both Arithmetic questions answered
   correctly, refreshing that filter shows the expected empty state.
8. Click **Log out**. The backend invalidates the session, the workspace clears
   mastery/memory/recent-activity state, and the login view shows the signed-out
   notice. Restarting the backend invalidates the in-memory session; the next
   authenticated action receives `401`, clears the workspace, and shows the
   session-expired login notice.

### When Geniffy is unavailable

- **Offline fallback (recommended for a live presentation):** leave
  `GENIFFY_API_KEY` blank. Confirmation still commits locally and mastery still
  progresses; **Recall memory** honestly shows temporary unavailability and
  adaptive selection falls back to ordinary ID order. Present the local
  confirmation/mastery loop and explicitly state that live Geniffy persistence and
  recall are not being demonstrated.
- **Configured but failing/unreachable provider:** confirmation remains committed
  locally even if the after-commit provider write fails. Recall returns `503`; sync
  errors are bounded and retried by the backend scheduler while the row is `PENDING`,
  but sync status is not exposed in the UI or API. Because the provider call runs in
  the confirmation request's after-commit path, a configured but unreachable
  provider can delay the confirmation response for the configured connect/read
  timeout window (`GENIFFY_TIMEOUT_SECONDS` each; default 10 seconds) and can slow
  adaptive refresh responses by the same timeout window.
- **Persistent-data fallback:** if the seeded accounts already have persisted
  mastery history, show the authoritative current count/`Mastered` state when
  available, or confirm a different misconception to show the local confirmation and
  `0/2 IN_PROGRESS` card. Most other seeded misconceptions have only one mapped
  question, so they cannot complete a fresh two-question mastery path through the
  adaptive UI. Do not reset or delete the database for the demo; refer to the
  automated `MasteryWorkflowIntegrationTest` (mocked Geniffy) as the repeatable
  verification of both qualifying attempts.

### Cleanup without deleting persistent data

```bash
# Stop the frontend and backend terminals with Ctrl-C.
docker compose stop postgres
# Or, to stop and remove the container while keeping the named volume:
docker compose down
```

Do not run `docker compose down -v` or delete/truncate database rows as part of demo
cleanup. If you used curl cookie jars, remove only those temporary files (for example
`/tmp/mistakemap-*.txt`). The React app stores no demo state in browser storage, so
logging out or reloading clears user-specific UI state.

### Demo limitations and setup notes

- No live Geniffy call has been verified in this repository; all provider behavior
  claims rely on the documented contract and mocked tests.
- Only the two Arithmetic questions share a misconception key in the seed, so the
  full two-qualifying-attempt UI demonstration depends on that pair and on an
  account that has not already correctly answered both.
- There is no student-wide confirmed-misconception or attempt-history endpoint, and
  recent activity/mastery focus are session-only in the browser. After reload or
  logout, old confirmed attempts cannot be selected from the UI without an external
  attempt ID.
- No endpoint creates demo accounts or resets progress. The two seeded student
  accounts are the only student login choices (plus the separate read-only teacher
  account); a fresh `0/2` -> `Mastered` run on a reused account may require an
  intentionally separate fresh local database outside this no-deletion runbook.
- Geniffy sync status, retry count, and error codes are observable only in the
  database, not in the student UI or an API.

## Batch 10 read-only teacher misconception analytics

This batch adds a local demo teacher identity, server-side role enforcement, a
read-only aggregated analytics API, and a teacher dashboard. It does not add
analytics write endpoints or include raw student records in teacher responses.

### Teacher identity and authorization

`V7__teacher_demo_identity.sql` is forward-only and:

- adds `app_user.role VARCHAR(20) NOT NULL DEFAULT 'STUDENT'` with a check constraint
  allowing `STUDENT` and `TEACHER`;
- leaves existing `demo_student_1` and `demo_student_2` rows as `STUDENT`;
- seeds `demo_teacher` with display name `Demo Teacher` and role `TEACHER`.

The existing demo auth convention is preserved:

```text
POST /api/v1/auth/demo-login    {"username":"demo_teacher"}
GET  /api/v1/auth/me
POST /api/v1/auth/demo-logout
```

- Login accepts only a seeded `app_user.username`; role comes from the database row,
  never from the request body or query parameters. Auth responses include `role`.
- Both student and teacher sessions can call `/api/v1/auth/me` and demo logout.
- Existing student endpoints (`/api/v1/questions`, `/api/v1/questions/adaptive`,
  `/api/v1/attempts`, `/api/v1/memory/briefing`) call the student role check: missing
  sessions return `401 Demo login required`, while teacher sessions receive `403
  Student access required`.
- Teacher analytics calls the teacher role check: missing sessions return `401 Demo
  login required`, student sessions return `403 Teacher access required`, and only
  `TEACHER` sessions are allowed. Session user ID/role is server-derived; client
  `role`, `studentId`, or `space` values are ignored.

### Endpoint contract

```text
GET /api/v1/teacher/analytics/misconceptions?topic=&exam=
```

Requires a teacher session. `topic` and `exam` are optional, trimmed, and
case-insensitive filters applied to the originating question for each confirmed
record. There is no write, delete, or mutation analytics endpoint.

Example response shape:

```json
{
  "summary": {
    "totalAffectedStudents": 2,
    "totalConfirmedRecords": 3,
    "mostFrequentMisconceptions": [
      {
        "misconceptionKey": "arithmetic.denominator_addition",
        "label": "Denominator addition",
        "topic": "Arithmetic",
        "exam": "JEE_ADVANCED",
        "affectedStudentCount": 2,
        "confirmedRecordCount": 3
      }
    ]
  },
  "misconceptions": [
    {
      "misconceptionKey": "arithmetic.denominator_addition",
      "label": "Denominator addition",
      "topic": "Arithmetic",
      "exam": "JEE_ADVANCED",
      "affectedStudentCount": 2,
      "confirmedRecordCount": 3
    }
  ]
}
```

Aggregation rules:

- Only `student_misconception.confirmation_state = 'CONFIRMED'` rows are included.
  `PROPOSED` records and their proposed keys are excluded.
- Rows are aggregated in PostgreSQL by confirmed misconception key/label and the
  originating question's topic/exam context, using `COUNT(DISTINCT attempt.student_id)`
  for affected students and `COUNT(student_misconception.id)` for confirmed records.
  The repository returns a DTO projection rather than loading individual records into
  application memory.
- `misconceptions` is ordered by distinct affected students descending, confirmed
  records descending, then misconception key/topic/exam ascending. The summary's
  `mostFrequentMisconceptions` contains the first three ranked groups.
- `summary.totalAffectedStudents` is the distinct student count across all filtered
  confirmed records, not a sum of per-row counts, so one student confirmed under
  multiple misconceptions is counted once in the summary.
- Responses contain only aggregated keys, catalog labels, originating topic/exam, and
  counts. They do not expose usernames, student IDs, display names, submitted answers
  or reasoning, session data, credentials, or Geniffy memory text.

Example teacher session:

```bash
COOKIE_JAR=/tmp/mistakemap-teacher-cookie.txt

curl -s -c "$COOKIE_JAR" -H 'Content-Type: application/json' \
  -d '{"username":"demo_teacher"}' \
  http://localhost:8080/api/v1/auth/demo-login

curl -s -b "$COOKIE_JAR" \
  'http://localhost:8080/api/v1/teacher/analytics/misconceptions?topic=Arithmetic&exam=JEE_ADVANCED'
```

### Teacher dashboard

Selecting `demo_teacher` in the React login dropdown opens the read-only teacher
dashboard with:

- summary figures for distinct affected students, confirmed records, and grouped
  concept patterns;
- a ranked misconception list with key, label, topic/exam tags, distinct student and
  confirmed-record counts, and relative bars;
- a priority list of the top confirmed misconceptions from the API summary;
- optional topic/exam filters, with a clear-filters action and filter-preserving
  reload/retry behavior;
- explicit loading, empty, and recoverable error states, plus the existing topbar
  logout action.

The teacher workspace only renders data returned for the current authenticated
session. A `401` clears the session through the existing expired-session path and
unmounts the teacher workspace; changing accounts or logging back in creates a fresh
workspace, so previously displayed teacher analytics do not leak into a new session.
The existing student workspace and student flows are preserved.

### Batch 10 tests and limitations

- `TeacherAnalyticsWorkflowIntegrationTest` covers teacher access, unauthenticated
  `401` and student-session `403` denial, teacher role isolation from student
  endpoints, empty datasets, confirmed-only aggregation, distinct affected-student
  counts with duplicate confirmed records, case-insensitive topic/exam filters and
  empty filter matches, and absence of private fields in responses.
- `FlywayMigrationTest` verifies all seven migrations, the teacher seed row, and the
  existing student seed rows.
- Teacher analytics have no per-student drilldown, pagination, export, write/mutation
  actions, or analogous live Geniffy metrics by design. Grouping by originating
  question context means one misconception key can appear in multiple rows if it is
  confirmed on questions with different topics or exams.
- Teacher accounts are deterministic local demo identities only; there is no user
  administration UI or production authentication. Statistics reflect persisted local
  database rows, not in-memory frontend state or Geniffy responses.

## Batch 11 shared-syllabus context

This batch adds a narrowly scoped shared curriculum context that complements
per-student Geniffy memory and adaptive practice. No new endpoint, frontend flow, or
database migration is required; the seven existing Flyway migrations are unchanged.

### Shared space and local syllabus catalog

- The shared space identifier is the fixed constant
  `shared_syllabus_catalog_v1` from `SharedSyllabusSpaceResolver`. It is never
  derived from a student ID, session, or username, and is distinct from each
  student's `student_<internal AppUser id>` space.
- `SharedSyllabusObjectiveCatalog` derives a small deterministic set of seven public
  objectives from the existing active question catalog by grouping its `exam`,
  `topic`, and `subtopic` fields and collecting the linked public misconception
  keys. No new syllabus table, seed, or LLM is introduced.
- `SharedSyllabusContextService` reuses `GeniffyClient.briefing(...)` with the fixed
  shared space, a fixed public cue, project `mistakemap`, and a 2000-character
  budget. It does not accept a student identity or include usernames, student IDs,
  answers, reasoning, session data, or private misconception records.
- Recalled shared memory text is matched only against the local public objectives
  using conservative deterministic rules: objective/misconception key substring,
  topic-plus-subtopic phrase, or at least two overlapping topic/subtopic/
  misconception tokens (exam tokens alone do not count). Unmatched text is ignored.
  Raw shared briefing text, misconception keys, and space names are never returned
  by the adaptive API.

### Adaptive ranking and fallback

Adaptive selection still loads eligible active questions, excludes questions already
answered correctly, uses only locally persisted `CONFIRMED` misconceptions as
personal signals, and recalls the student's own space as before. If shared recall
produces a matched public objective, it adds only a low-precedence relevance tier:

1. score `4`: question targets a confirmed misconception key matched by the
   student's recalled memory;
2. score `2`: question shares the topic or subtopic of a matched confirmed personal
   signal;
3. score `1`: question matches a shared syllabus objective for the selected
   eligible exam/topic context;
4. score `0`: unrelated eligible question.

Ties remain ordered by question `id` ascending, with duplicates removed and the
limit applied after ranking. Shared context can therefore order otherwise
unprioritized questions but can never outrank a confirmed personal misconception
match or its preferred topic/subtopic. If personal recall has no matched signal and
shared context is empty, unavailable, malformed, or unmatchable, adaptive questions
fall back to ordinary question ID order exactly as before. Grading, authentication,
mastery transitions, teacher analytics, and the existing `/api/v1/memory/briefing`
`503` behavior are unchanged.

### Privacy, offline behavior, and limitations

- Only public catalog-derived objectives and fixed public request parameters are
  used for shared context. There is no shared-space write endpoint, no student write
  path, no shared-space seeding call, and no shared-space deletion/`forgetSpace`
  route added.
- Provider failures, missing `GENIFFY_API_KEY` configuration, null responses, blank
  memory entries, and malformed shared payloads are caught in
  `SharedSyllabusContextService`; logs contain only a coarse status or exception
  class, and adaptive selection returns `200 OK` using the existing fallback.
- The shared space is read-only in this batch. It must be provisioned and populated
  out of band with public syllabus objective memories; this repository does not
  assume Geniffy auto-provisioning or `external_id` upsert behavior for that space.
  If it is absent or empty, shared context is simply unavailable and adaptive
  behavior matches the pre-Batch-11 fallback. No live Geniffy request has been
  verified.

## Run the frontend

In a second terminal:

```bash
cd frontend
npm install
npm run dev
```

Open `http://localhost:5173`. The Vite development server proxies `/api` requests
to `http://localhost:8080` by default. The React demo signs in with a seeded demo
student, loads adaptive questions, submits attempts, confirms proposed
misconceptions, tracks backend-reported mastery progress in the Mastery progress
card, requests an on-demand memory briefing, and keeps a session-only
recent-activity list. Signing in as `demo_teacher` opens the read-only Batch 10
teacher analytics dashboard instead. React never talks to Geniffy directly.

To build the frontend:

```bash
cd frontend
npm run build
```

## Run backend tests

```bash
cd backend
mvn test
```

The test suite includes:

- `HealthControllerTest` — verifies `/api/health`
- `GeniffyClientContractTest` — mocked HTTP contract tests for the documented
  Geniffy add-memory, briefing, forget-space, and error-mapping paths
- `AnswerGraderTest` — unit tests for deterministic answer normalization and grading
- `StudentAttemptWorkflowIntegrationTest` — full Spring Boot + MockMvc + Testcontainers
  workflow tests for demo sessions, question filtering and hidden answers,
  deterministic grading, idempotency, proposed/confirmed/corrected misconceptions,
  mastery-event persistence, ownership checks, validation, and HTTP status codes
- `MasteryWorkflowIntegrationTest` — mocked-Geniffy MockMvc/Testcontainers tests for
  first/second qualifying correct attempts, idempotent attempt replay, wrong answers,
  unrelated questions, pre-confirmation attempts, student isolation, independent
  misconceptions, shared-attempt mapping to two keys, duplicate confirmations, and
  concurrent distinct/replayed submissions producing a single transition
- `FlywayMigrationTest` — starts a disposable PostgreSQL 16 Testcontainer, applies
  all 7 Flyway migrations from scratch, verifies schema and seed counts, verifies
  the V4-to-V5 upgrade preserves existing misconceptions while backfilling only
  confirmed rows into `geniffy_memory_sync`, verifies V5-to-V6 preserves `CONFIRMED`
  events while backfilling a single `MASTERED` transition anchored to the second
  qualifying attempt, and verifies the V7 teacher role/seed migration
- `TeacherAnalyticsWorkflowIntegrationTest` — MockMvc/Testcontainers tests for
  teacher-only analytics authorization, unauthenticated/student denial, role
  isolation, empty datasets, confirmed-only aggregation, distinct affected-student
  counts, topic/exam filters, and private-data exclusion
- `GeniffySpaceResolverTest` — verifies deterministic student space derivation and
  invalid identity handling
- `GeniffyMemoryWorkflowIntegrationTest` — mocked-Geniffy integration tests proving
  confirmed-only writes, sync `PENDING`/`SYNCED`/`FAILED` transitions, stable external
  IDs, bounded repeated failures, retry recovery, no writes for unconfirmed/correct
  attempts, duplicate-confirmation protection, isolated student spaces, outage
  resilience, authenticated recall, malformed/null recall handling, hidden internal
  identifiers, and generic `503` failures
- `GeniffyMemorySyncRetryIntegrationTest` — mocked-Geniffy integration test proving
  the scheduled retry query/delivery path retries a failed write with the same
  external ID and reaches `SYNCED` while preserving local confirmation
- `AdaptiveQuestionRankerTest` — Spring-free unit tests for deterministic strong,
  topic, shared-context, and unrelated ranking tiers, free-text matching, duplicate
  removal, and fallback ordering
- `AdaptiveQuestionWorkflowIntegrationTest` — mocked-Geniffy MockMvc/Testcontainers
  tests for confirmed-misconception prioritization, per-student memory/space
  isolation, empty/malformed/failed/missing-config/unmatchable fallback, ignored
  unconfirmed proposals, exam/topic/limit handling, correctly-answered exclusion,
  `401` auth, and hidden answers/explanations/internal identifiers
- `SharedSyllabusSpaceResolverTest` — verifies the fixed shared space constant is
  distinct from student spaces
- `SharedSyllabusContextServiceTest` — mocked-Geniffy unit tests for fixed shared
  request data, local objective matching, null/malformed/empty/unmatchable
  responses, and provider/runtime failure fallback
- `SharedSyllabusContextIntegrationTest` — mocked-Geniffy MockMvc/Testcontainers
  tests proving shared/student space separation, public-only shared requests,
  shared-context prioritization, authoritative personal confirmed-misconception
  ranking, shared recall failure/malformed fallback, and deterministic seeded
  syllabus objectives

If Docker is unavailable, the Testcontainers-backed migration test is disabled
automatically. In that case, start PostgreSQL with Compose and run the backend so
Flyway still applies the migrations against a fresh development database.

## Curated Batch 1 seed content

The seed includes 8 misconceptions and 8 deterministic-answer questions spanning:

- Arithmetic / fractions, including `1/2 + 1/3 = 5/6`
- Algebra / implications
- Combinatorics / counting and inclusion-exclusion
- Probability / sample spaces
- Logic / quantifiers
- Geometry / triangle angles

Every question has an exact expected answer and a written explanation.

## Geniffy integration contract

All Geniffy calls happen server-side in `GeniffyClient`; React never receives the
API key or space identifier. The adapter is based on the existing source and mocked
contract tests, not on a live provider verification.

### Request and response

```text
POST   /v1/memories                add a confirmed misconception memory
POST   /v1/briefing                recall a student memory briefing
DELETE /v1/spaces/{space}          forget a student's space (client method only; no API route)
```

Authentication and space headers on each request:

```http
Authorization: Bearer <GENIFFY_API_KEY>
X-Geniffy-Space: student_<internal AppUser id>
```

- `POST /v1/memories` sends
  `{text, title, said_at, external_id, labels}` and expects
  `{source: {id, kind, title, status, external_id}}`. MistakeMap sends
  `text` containing the confirmed key, label, description, question context, and
  prompt; `said_at` as the UTC confirmation date (`YYYY-MM-DD`); `external_id` as
  `confirmed-misconception-<student_misconception.id>`; and labels for
  `kind`, `misconception`, `exam`, `topic`, and `question`. Reasoning, session data,
  username, and credentials are not included.
- `POST /v1/briefing` sends
  `{cue, project, budget_chars}` with the fixed cue, project `mistakemap`, and budget
  `2000`, and expects `{briefing, memories: [{id, text, kind, status}], cursor}`.
  Only briefing text and up to 10 non-blank memory summaries (`text`, `kind`,
  `status`) are exposed through `/api/v1/memory/briefing`.
- `DELETE /v1/spaces/{space}` is implemented in the client but no controller invokes
  it.

### Configuration, timeouts, and errors

- `GENIFFY_BASE_URL` defaults to `https://api.geniffy.com`; `GENIFFY_API_KEY` is
  required before any request; a non-blank space is required before any request.
- `GENIFFY_TIMEOUT_SECONDS` defaults to `10` and sets both connect and read timeouts.
  The underlying REST client has no built-in retry loop; retries are the bounded
  database-backed sync mechanism in Batch 6.
- HTTP error responses are mapped to `GeniffyException` with the HTTP status and an
  optional `X-Request-ID` header value. Response bodies and transport details are not
  returned to clients or logged. Recall failures return generic `503`; write failures
  are persisted as bounded retry state.

### Provider-contract uncertainties

- The source ID returned by `POST /v1/memories` differs from any learned memory ID
  needed for corrections; this project does not persist or link either ID beyond the
  stable `external_id`.
- Whether Geniffy treats `external_id` as an idempotency key/upsert key is unknown, so
  repeated retries cannot be claimed to be exactly-once at the provider.
- No create/resolve space endpoint is present in the adapter. Spaces are addressed
  implicitly by `X-Geniffy-Space`; provider auto-provisioning behavior is unknown.
- Live cross-session recall and persistence have not been verified.

## Batch 4/6/7 exclusions

Not implemented in these batches:

- Live Geniffy verification against a real API key or memory space
- Persisted Geniffy source/learned-memory ID linkage or provider-side corrections
- Manual admin/API visibility or replay controls for `geniffy_memory_sync`
- Memory corrections, individual memory retrieval/deletion, or a `forgetSpace` API
- LLM-based memory interpretation or semantic embeddings
- Mastery decay/relapse rules or broader mastery reporting beyond the student
  mastery progress card (read-only teacher analytics are covered in Batch 10 above)
- Per-question multiple-choice options or choices column
- Production authentication, passwords, or permissive CORS configuration

Use synthetic test data only.

## Future scope

Later batches can verify the live Geniffy contract explicitly, add correction and
memory-ID linkage, expose sync status safely to operators, extend teacher reporting
beyond read-only misconception aggregates, add additional adaptive selection signals,
and support mastery review/relapse policies.
