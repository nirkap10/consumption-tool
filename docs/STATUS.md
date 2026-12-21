# Status — 2026-12-21

## Where we are

Steps 1 to 9 done and merged into `main` (PR #1, #2, #4, #5, #6, #8, #10, #11 and #12).
**v1 is complete.** After v1, item 1 of PLAN's list ("Trustworthy balance") is
done and merged (PR #13 and #14).

Step 1: Spring Boot skeleton, Postgres in Docker, `GET /api/v1/ping`.

Step 2: four Flyway migrations create the four tables: `V1` organizations (written by Nir),
`V2` users, `V3` usage_events with its two indexes, `V4` grants. Each table has a
JPA entity in `entity/` and a Spring Data repository in `repository/`. The app boots
with `ddl-auto: validate`, so Hibernate has confirmed the entities match the tables.

Step 3: `POST /organizations` and `POST /users`, both returning `201` with `{"id": ...}`.
A new user starts with `remaining_credit = monthly_allowance`. Request bodies are
validated (400), and an unknown `organizationId` returns 404. Checked with curl.

Step 4: `GET /users/{userId}/balance` returns `200 {"remainingCredit": N}`. Unknown user
is 404, a malformed id is 400. Checked with curl.

Step 5: `POST /usage` writes the event row (with the user's organization id),
lowers `remaining_credit` via `User.spend`, and returns `201 {"remainingCredit": N}`.
Over-spending drives the balance negative and still succeeds. `occurredAt` defaults
to now. Unknown user is 404; missing fields or `tokensUsed <= 0` are 400. Checked
with curl and in the `usage_events` table.

Step 6: `POST /grants` writes the grant row (with
the user's organization id), raises `remaining_credit` via `User.grant`, and returns
`201 {"remainingCredit": N}`. `reason` is optional; `granted_at` is set by the
database. Unknown user is 404; missing or non-positive `amount` is 400. Checked with
curl and in the `grants` table. Written by Nir, fixed up with Claude.

Step 7: `GET /reports/monthly` with exactly one of `userId` / `organizationId`, and
an optional `month` (`YYYY-MM`, UTC, defaults to the current month). Returns
`month`, `totalTokens` and `byService`; `byUser` only for organization reports.
Neither or both ids, or a bad month, is 400; unknown id is 404. Checked with curl
against seeded events across two users, two services, three months and a second
organization, including events at 23:59:59 and 00:00:00 on the month boundary.

Step 8: a `@Scheduled` job at midnight UTC on the 1st, plus `POST /admin/reset`
(returns `{"usersReset": N}`), sets every `remaining_credit` back to
`monthly_allowance`. Checked with curl: a spent-and-granted balance and a negative
balance both returned to their allowance; usage events were untouched.

Step 9: the README covers the problem, the two-call flow, the API, how to run it, and a
copy-paste walkthrough in both Bash and Windows PowerShell — both were run as
written and give the numbers shown. `UsageFlowTest` has 5 tests over the usage flow
(starting balance, exact decrement, negative balance, 404, 400); `mvn test` is green.
The tests need the docker-compose Postgres running.

Trustworthy balance (PR #13, branch `trustworthy-balance`): usage and grants each
run in one transaction and change the balance with a single SQL `UPDATE`
(`UserRepository.spend()` / `addCredit()`) — the transaction and the usage update
written by Nir, checked by Claude. `POST /usage` now requires an `eventId`; a
repeated one returns `200` with the current balance and changes nothing (`V5`
adds `event_id` with a unique constraint). README updated.

Grant `eventId` (PR #14, branch `grant-event-id`): Nir's call, because whoever sends
a grant will resend it if no response comes back. `POST /grants` now requires an
`eventId` and treats a repeat the same way as usage (`V6` adds `grants.event_id`
with a unique constraint). Both services return a shared `BalanceResult`
(`remainingCredit`, `duplicate`). `UsageFlowTest` now has 10 tests (adds since v1:
same `eventId` twice and missing `eventId`, for both usage and grants, plus a
grant raising the balance); `mvn test` is green.

Commit `464af38` (straight to `main`): an `//idempotent` comment on `eventId` in
`UsageEvent` and `Grant`. No behaviour change.

Step 10 (feedback from Mordi, the mentor, 2026-10-12), branch
`step-10-mentor-feedback`, **merged** (PR #15). `V7` applied cleanly
to the local database; `mvn test` is green (12 tests). The log showed the
handler's `WARN` lines for 400, 404 and 409 as expected.

- Unique `eventId`: already covered by `V5` / `V6` (the unique constraint also
  creates an index, so `existsByEventId` is a fast lookup). Nothing to build.
- Client gives the organization id: `POST /organizations` requires `id` (any
  string, up to 255); a repeated id is `409`. `V7` turns `organizations.id` and
  the three `organization_id` columns into `VARCHAR(255)`. Two new tests (409,
  missing id → 400).
- Logs: one `INFO` line per write (organization, user, usage, grant, repeated
  `eventId`, reset), console only.
- Errors: `ErrorHandler` (`@RestControllerAdvice`) answers every error with
  `{"status", "error"}` and logs each 4xx as `WARN`, each 500 as `ERROR` with the
  stack trace.
- Auditing: deferred (DECISIONS 2026-10-13).

Step 11 (reservations, DECISIONS 2026-10-19), branch `step-11-reservations`,
**merged** (PR #16). `V8` adds `usage_events.reserved_until`; `POST
/reservations` takes credit only if there is enough (`409` if not); `POST
/usage` with the same `eventId` confirms it; a job every 30 seconds gives
expired reservations back; reports leave out waiting reservations.

Step 12 (report page, DECISIONS 2026-10-21 and 2026-10-28), branch
`step-12-report-page`, **merged** (PR #17). `GET /reports` is a Thymeleaf page
(`ReportPageController`, `templates/report.html`): a User/Organization dropdown,
an id box and a month picker; the total, a "By service" table, a "By user"
table for organizations, and a bar chart of tokens by service at the bottom
(plain CSS, no JavaScript). Errors show on the page. Same numbers as `GET
/api/v1/reports/monthly`, checked in the browser; `mvn test` is green (18).

Docker image (commit `1ef33d2`, straight to `main`, 2026-12-19): a two-stage
`Dockerfile` (Maven + JDK 21 builds the jar with `-DskipTests`, then a JRE 21
image runs it). `docker-compose.yml` gains a `consumption-service` service that
builds from it, waits for a healthy Postgres and reaches it as `postgres:5432`.
The image tag comes from the `VERSION` variable, set by hand; unset, it is
`latest`.

Step 13, part 1 (CI), branch `step-13-ci`, **merged** (PR #18).
`.github/workflows/ci.yml` runs on every push to any branch: a `postgres:16`
service container, Java 21, `mvn -B test` (18 tests green on GitHub), then
`docker build` and `docker push` to `ghcr.io/nirkap10/consumption-tool`, tagged
with the commit SHA and `latest` (DECISIONS 2026-12-20). The first push to
ghcr.io was denied; Nir fixed the package access and the re-run passed.

JWT check and Swagger (DECISIONS 2026-12-21), branch `jwt-check-and-swagger`,
**merged** (PR #19). Every `/api/v1` call, `/ping` included, needs
`Authorization: Bearer <token>`; `TokenInterceptor` checks the issuer
(`consumption.jwt-issuer`) and the expiration, and answers `401` otherwise. **The
signature is not checked, so the API is still not protected.** `JwtDemo` (test
code) creates tokens. Swagger UI is at `/swagger-ui/index.html`; the request classes
in `dto/` carry its example bodies (`@Schema`), and usage, grants and reservations
list both `201` and `200` (`@ApiResponse`). `mvn test` is
green (24 tests, 6 of them new in `TokenCheckTest`). The README walkthrough got
the header but was not re-run.

PRs are merged by Nir without waiting for a mentor review (see DECISIONS). Work in
PLAN gets a branch and PR; small unplanned code changes may go straight to `main`
(DECISIONS 2026-10-13).

## Next

- **Step 13, part 2 — more integration tests**: the report, the reset, the
  balance 404 and the report page (see PLAN). Not started.
- Real auth: check the token's signature once there is a real issuer (DECISIONS
  2026-12-21). Until then the JWT check protects nothing.
- Smaller leftover from item 1: make the monthly reset one atomic `UPDATE`
  inside a transaction.

## Open questions

- Who will issue the real tokens? Needed before the signature can be checked.
- `/reports` and the Swagger page are open without a token: a browser cannot add
  the header when it opens a page.
- The README's API table is missing `POST /reservations` and the `/reports` page.

- Deployment (the CD part of CI/CD): not decided, and not in PLAN yet. Nir is
  trying an Oracle Cloud Always Free ARM VM (Ampere A1, Ubuntu 24.04, 1 OCPU /
  6 GB); creating it fails with "Out of capacity" (2026-12-20, region has only
  AD-1). Options: keep retrying, upgrade the Oracle account to Pay As You Go,
  or a paid x86 VM (e.g. Hetzner, about €4/month). An ARM VM needs CI to build
  on `ubuntu-24.04-arm`. Idea for later: the VM pulls the image from ghcr.io
  and a deploy job runs `docker compose pull && up -d` over SSH. Auth is needed
  before it runs anywhere public; until then the VM firewall should allow port
  8080 only from Nir's IP.
- CI pushes `latest` from every branch, so `latest` can be an unfinished
  branch. Limit it (e.g. push or deploy only from `main`) before any deploy
  pulls `latest`.
- `grants` has no index on `user_id`. Fine today (no frequent query looks up
  grants by user); add one if such a query appears.

- Maven wrapper (`mvnw`): would let someone build without installing Maven. Still
  not added; the README tells people to install Maven.
- A usage report or grant arriving while the monthly reset runs can still be
  overwritten (see DECISIONS 2026-10-05). Usage and grants on their own are safe now.
- `notes/` (Nir's learning notes, e.g. `notes/step-3-explained.md`) is untracked.
  Decide whether to commit it or add it to `.gitignore`.
- The GitHub CLI (`gh`) is installed now; Claude opened PR #18 with it. Nir
  still merges.
- Direct use of AI tools (e.g. an employee using Claude Code or ChatGPT with a
  company account) is not covered: no company code sits in the middle, so nobody
  sends us usage or asks for the balance. The tool fits AI that is wrapped in the
  company's own code. Possible later: importers that pull usage from provider
  usage APIs or tool telemetry (recording only, no up-front balance check), using
  the provider's record id as `eventId`. Also worth stating this scope in the
  README. Notes in `notes/architecture-direct-ai-tools.md` (2026-10-05).
- "Clients give the organization id" (Step 10): today we look up the organization
  from the user. Ask the mentor whether callers should send it, and what happens
  if it does not match the user's organization.
- Nothing blocking the design. The deferred items (auth, a transactional reset,
  customers) are all recorded in `DECISIONS.md`.
