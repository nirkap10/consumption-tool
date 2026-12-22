# Consumption Tool

Tracks how much of a company's services its employees consume, and answers whether
an employee still has credit left.

## The problem

A company offers its employees internal services (an AI chat, a search tool,
anything) and gives each employee a monthly budget. Someone has to keep count: how
much has each employee used, how much is left, and what did the company spend its
budget on this month. This tool is that counter.

## How it works

It is **advisory, never a gateway**. It does not sit between the employee and the
service. The company's own system makes two calls:

```
Company's system ──(1) GET balance ──► Consumption Tool
       |                                (Spring Boot + Postgres)
       ├──(2) calls the service itself ──► (not involved)
       |
       └──(3) POST usage ─────────────► Consumption Tool
```

1. **Before** the call: "does this employee have credit?" — we answer with a number.
2. The company calls its service itself. We are not involved.
3. **After** the call: "this employee used N" — we record it.

The company decides what to do with our answer — this tool never blocks a call.
Usage is always recorded, even when it takes the balance below zero, because by
then it has already happened.

A **token** is a generic unit. Each organization decides what its own services cost
in tokens; this tool stores and reports quantities, and does no pricing.

Every user gets a **monthly allowance**. Admins can add extra credit with **grants**.
On the 1st of each month (UTC) every balance resets to the allowance; unused credit
does not roll over.

## API

Base path `/api/v1`. Swagger lists the same calls and lets you try them:
`http://localhost:8080/swagger-ui/index.html` (see "Running it").

### The token

Every call needs a JWT in the header `Authorization: Bearer <token>`. Its issuer
(`iss`) must be `consumption-tool` and it must not be expired (`exp`), otherwise the
answer is `401`. **The signature is not checked yet**, because there is no real issuer,
so this does not protect the API: anyone can write a token that passes. Create a
token with `JwtDemo` (see "Running it").

### Errors

`400` bad input · `401` missing or bad token · `404` unknown id · `409` conflict (see
each call) · `500` anything unexpected. Every error has the same body:

```json
{ "status": 400, "error": "tokensUsed: must be greater than 0" }
```

### Ids

- **Organization `id`**: the client's own id for the organization, any text up to 255
  characters (e.g. `"acme-1"`). Used everywhere `organizationId` appears.
- **`userId`**: a UUID that `POST /users` returns.
- **`eventId`**: any text up to 255 characters, picked by the caller, unique per real
  usage, grant or reservation. Sending the same `eventId` again (a retry) changes
  nothing and answers `200` with the current balance.

### POST /organizations

Creates an organization.

```json
{ "id": "acme-1", "name": "Acme" }
```

Both required. Answer `201`:

```json
{ "id": "acme-1" }
```

`409` if the id already exists.

### POST /users

Creates an employee who starts with the full allowance.

```json
{ "organizationId": "acme-1", "monthlyAllowance": 1000 }
```

Both required; `monthlyAllowance` is 0 or more. Answer `201`:

```json
{ "id": "3fa85f64-5717-4562-b3fc-2c963f66afa6" }
```

`404` if the organization does not exist.

### GET /users/{userId}/balance

How much credit the employee has left. No body. Answer `200`:

```json
{ "remainingCredit": 750 }
```

`404` for an unknown user, `400` if `userId` is not a UUID.

### POST /usage

Records tokens the employee used. **Always records**, even without enough credit: the
balance may go negative.

```json
{ "eventId": "usage-1", "userId": "3fa85f64-5717-4562-b3fc-2c963f66afa6", "serviceName": "chat", "tokensUsed": 250 }
```

| Field | Required | Notes |
|---|---|---|
| `eventId` | yes | see "Ids" |
| `userId` | yes | |
| `serviceName` | yes | any text up to 255 characters, e.g. `"chat"` |
| `tokensUsed` | yes | more than 0 |
| `occurredAt` | no | when it happened, e.g. `"2026-12-22T10:15:00Z"`; left out, the app uses the current time |

Answer `201` (`200` for a repeated `eventId`):

```json
{ "remainingCredit": 750 }
```

`404` for an unknown user. If the `eventId` belongs to a waiting reservation, this
call confirms it (see the next call).

### POST /reservations

Takes credit **before** the use, only if there is enough.

```json
{ "eventId": "usage-2", "userId": "3fa85f64-5717-4562-b3fc-2c963f66afa6", "serviceName": "chat", "tokens": 100 }
```

All required; `tokens` is more than 0. Answer `201` (`200` for a repeated `eventId`):

```json
{ "remainingCredit": 650 }
```

`409` if the balance is too low (nothing is taken), `404` for an unknown user.

Then send `POST /usage` with the **same `eventId`** and the real `tokensUsed`: only
the difference is charged, so using less gives the rest back. If that call does not
come within 3 minutes (`consumption.reservation-minutes`), the reservation expires
and its tokens go back; a later `POST /usage` is then recorded as normal usage.
Waiting reservations are not in the monthly report.

### POST /grants

Adds extra credit.

```json
{ "eventId": "grant-1", "userId": "3fa85f64-5717-4562-b3fc-2c963f66afa6", "amount": 500, "reason": "extra budget" }
```

`eventId`, `userId` and `amount` (more than 0) required; `reason` optional, up to 255
characters. Answer `201` (`200` for a repeated `eventId`):

```json
{ "remainingCredit": 1250 }
```

`404` for an unknown user.

### GET /reports/monthly

Usage for one month. No body; query parameters:

| Parameter | Required | Notes |
|---|---|---|
| `userId` **or** `organizationId` | exactly one | |
| `month` | no | `YYYY-MM`, in UTC; default the current month |

Example: `/api/v1/reports/monthly?organizationId=acme-1&month=2026-12`. Answer `200`:

```json
{
  "month": "2026-12",
  "totalTokens": 1000,
  "byService": { "chat": 700, "search": 300 },
  "byUser":    { "<user1>": 400, "<user2>": 600 }
}
```

`byUser` appears only in organization reports. `400` for neither or both ids or a bad
month, `404` for an unknown id.

### POST /admin/reset

Sets every user's balance back to their monthly allowance. Usage history is kept.
It also runs on its own at midnight UTC on the 1st of each month. No body. Answer
`200`:

```json
{ "usersReset": 12 }
```

### GET /ping

Checks the app is up. No body. Answer `200`: `{ "status": "ok" }`

### The report page (not under /api/v1)

`http://localhost:8080/reports` is a web page for people, showing the monthly report
as tables and a chart. **It needs no token.**

## Running it

Needs **JDK 21**, **Maven** and **Docker Desktop** (running).

```
git clone https://github.com/nirkap10/consumption-tool.git
cd consumption-tool
docker compose up -d        # start Postgres 16
mvn spring-boot:run         # start the app on port 8080 (Flyway creates the tables)
```

Create a token (valid for one hour):

```
mvn -q test-compile exec:java "-Dexec.mainClass=com.nirkap.consumption.JwtDemo" "-Dexec.classpathScope=test"
```

Check the app is up: `curl -H "Authorization: Bearer <token>" localhost:8080/api/v1/ping`
→ `{"status":"ok"}`.

Swagger, a page that lists every call and lets you try it:
`http://localhost:8080/swagger-ui/index.html`. Click **Authorize** and paste the token
(without `Bearer`) first.

## Walkthrough

Copy-paste these in a **second** terminal while the app runs. The organization id
`acme-1` is ours to pick; replace `<token>` with the token created above and `<user>`
with the id the second call returns.
To run it a second time, pick a new id (e.g. `acme-2`): an id that already exists
answers `409`.

> **Windows PowerShell:** type `curl.exe`, not `curl` — in PowerShell `curl` is an
> alias for `Invoke-WebRequest`, which takes different arguments. The JSON quoting
> below is for Git Bash / macOS / Linux; the PowerShell versions follow.

**Bash (Git Bash, macOS, Linux):**

```
AUTH="Authorization: Bearer <token>"

# setup
curl -H "$AUTH" -X POST localhost:8080/api/v1/organizations -H 'Content-Type: application/json' \
  -d '{"id":"acme-1","name":"Acme"}'
curl -H "$AUTH" -X POST localhost:8080/api/v1/users -H 'Content-Type: application/json' \
  -d '{"organizationId":"acme-1","monthlyAllowance":1000}'

# the two calls the company's system makes
curl -H "$AUTH" localhost:8080/api/v1/users/<user>/balance                     # 1000
curl -H "$AUTH" -X POST localhost:8080/api/v1/usage -H 'Content-Type: application/json' \
  -d '{"eventId":"<new-id>","userId":"<user>","serviceName":"chat","tokensUsed":250}'    # 750
curl -H "$AUTH" localhost:8080/api/v1/users/<user>/balance                     # 750

# extra credit, the report, and the monthly reset
curl -H "$AUTH" -X POST localhost:8080/api/v1/grants -H 'Content-Type: application/json' \
  -d '{"eventId":"<new-id>","userId":"<user>","amount":500,"reason":"extra budget"}'     # 1250
curl -H "$AUTH" "localhost:8080/api/v1/reports/monthly?organizationId=acme-1"  # 250, service "chat"
curl -H "$AUTH" -X POST localhost:8080/api/v1/admin/reset                      # back to 1000
curl -H "$AUTH" localhost:8080/api/v1/users/<user>/balance                     # 1000
```

**Windows PowerShell** (`Invoke-RestMethod` parses the JSON for you):

```powershell
$api = "http://localhost:8080/api/v1"
$auth = @{ Authorization = "Bearer <token>" }
$org  = Invoke-RestMethod -Headers $auth -Method Post "$api/organizations" -ContentType "application/json" -Body '{"id":"acme-1","name":"Acme"}'
$user = Invoke-RestMethod -Headers $auth -Method Post "$api/users" -ContentType "application/json" `
          -Body "{`"organizationId`":`"$($org.id)`",`"monthlyAllowance`":1000}"

Invoke-RestMethod -Headers $auth "$api/users/$($user.id)/balance"                  # 1000
Invoke-RestMethod -Headers $auth -Method Post "$api/usage" -ContentType "application/json" `
  -Body "{`"eventId`":`"$(New-Guid)`",`"userId`":`"$($user.id)`",`"serviceName`":`"chat`",`"tokensUsed`":250}"   # 750

Invoke-RestMethod -Headers $auth -Method Post "$api/grants" -ContentType "application/json" `
  -Body "{`"eventId`":`"$(New-Guid)`",`"userId`":`"$($user.id)`",`"amount`":500,`"reason`":`"extra budget`"}"   # 1250
Invoke-RestMethod -Headers $auth "$api/reports/monthly?organizationId=$($org.id)" | ConvertTo-Json
Invoke-RestMethod -Headers $auth -Method Post "$api/admin/reset"
Invoke-RestMethod -Headers $auth "$api/users/$($user.id)/balance"                  # 1000
```

## Tests

```
docker compose up -d
mvn test
```

The tests start the whole app and talk to the Postgres from docker-compose, so
Docker must be running. They cover the usage flow: starting balance, usage lowering
it, over-spending going negative, a repeated `eventId` counted once (for usage and
grants), a grant raising it, unknown user (404) and invalid input (400). `TokenCheckTest`
covers the token check (401).

## Not built (on purpose)

Real auth (the token's signature is not checked), a transactional reset, pricing or currency, customers,
a UI, alerts, forecasting, rate limiting, an SDK, deployment. Each is recorded in
`docs/DECISIONS.md` with why it was left out and when to revisit it.

## Stack

Java 21 · Spring Boot 3 · PostgreSQL 16 (Docker) · Spring Data JPA · Flyway · Maven · JUnit 5

## Docs

- `docs/PLAN.md` — the roadmap
- `docs/STATUS.md` — where things stand
- `docs/DECISIONS.md` — why it is built this way
