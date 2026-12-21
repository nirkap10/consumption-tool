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

Every call needs a JWT in the header `Authorization: Bearer <token>`. Its issuer
(`iss`) must be `consumption-tool` and it must not be expired (`exp`), otherwise the
answer is `401`. **The signature is not checked yet**, because there is no real issuer,
so this does not protect the API: anyone can write a token that passes.

Base path `/api/v1`. Errors: `400` on bad input, `401` on a missing or bad token, `404` on an unknown id, `409` on an
organization id that already exists, `500` on anything unexpected. Every error has
the same body, with the reason in `error`:

```json
{ "status": 400, "error": "tokensUsed: must be greater than 0" }
```

| Method | Path | Body / query | Returns |
|---|---|---|---|
| POST | `/organizations` | `id`, `name` | `201 {"id"}` |
| POST | `/users` | `organizationId`, `monthlyAllowance` | `201 {"id"}` |
| GET  | `/users/{userId}/balance` | — | `{"remainingCredit"}` |
| POST | `/usage` | `eventId`, `userId`, `serviceName`, `tokensUsed`, optional `occurredAt` | `201 {"remainingCredit"}`, or `200` for a repeated `eventId` |
| POST | `/grants` | `eventId`, `userId`, `amount`, optional `reason` | `201 {"remainingCredit"}`, or `200` for a repeated `eventId` |
| GET  | `/reports/monthly` | `userId` **or** `organizationId`, optional `month` (`YYYY-MM`) | report, see below |
| POST | `/admin/reset` | — | `{"usersReset"}` |

The organization `id` is the client's own id for that organization, any string up
to 255 characters. It is used everywhere `organizationId` appears.

`eventId` is any string the caller picks, unique per real usage or grant. Sending
the same `eventId` again (a retry) changes nothing and returns `200` with the
current balance.

The monthly report (months are UTC; default is the current month):

```json
{
  "month": "2026-10",
  "totalTokens": 1000,
  "byService": { "chat": 700, "search": 300 },
  "byUser":    { "<user1>": 400, "<user2>": 600 }
}
```

`byUser` appears only in organization reports.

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
