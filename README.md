# KLX Learning Hub

Training management, compliance and learning insights for KLX Portugal. Hackathon KLX 2026, Team 8 (Atlas Lions).

The design and architecture documents are in [`documentation/`](documentation/). Start with
[ANALYSIS.md](documentation/ANALYSIS.md), [ARCHITECTURE.md](documentation/ARCHITECTURE.md) and
[24H_EXECUTION_PLAN.md](documentation/24H_EXECUTION_PLAN.md).

## Stack

| Layer | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4.2 (modular monolith), Spring Security (JWT resource server), Spring Data JPA, Flyway |
| Database | PostgreSQL 16 (Docker Compose) |
| Frontend | Angular 22 (standalone, strict), Angular CDK, Transloco (EN/FR/PT), design tokens in SCSS |
| Tests | JUnit 5, Testcontainers, Vitest |

## Prerequisites

- JDK 21 (`javac -version` must work; a JRE alone is not enough)
- Node.js 22 (see `frontend/.nvmrc`; with nvm: `nvm use` inside `frontend/`)
- Docker with Compose, usable by your user without `sudo` (needed for the database and the integration tests)

## First run

1. Create your local `.env` with random secrets. The file is git-ignored and created with mode 600.

   ```bash
   ./scripts/init-env.sh
   ```

2. Place the official participants package in `documentation/source/Participants/`.
   It holds pseudonymized personal data, so it is git-ignored and is never committed.

3. Start the database. It listens on `127.0.0.1:5433`, so it does not clash with a local PostgreSQL on 5432.

   ```bash
   docker compose up -d db
   ```

4. Build and test the backend. Integration tests (`*IT`) use Testcontainers and are skipped when Docker is not reachable.

   ```bash
   ./backend/mvnw -f backend/pom.xml verify
   ```

5. Run the backend on <http://localhost:8080>. It reads `../.env` automatically.

   ```bash
   cd backend && ./mvnw spring-boot:run
   ```

6. Install, test and run the frontend on <http://localhost:4200>. `/api` calls are proxied to the backend.

   ```bash
   cd frontend && npm ci && npm run test:ci && npm start
   ```

## Useful URLs (dev profile)

| URL | Purpose |
|---|---|
| <http://localhost:8080/actuator/health> | Health check (public) |
| <http://localhost:8080/swagger-ui.html> | API explorer (disabled in the `demo` profile) |
| <http://localhost:4200> | Web application |

## Configuration

All secrets come from environment variables (see [`.env.example`](.env.example)); none have defaults.

| Variable | Used by | Notes |
|---|---|---|
| `DB_OWNER_USER` / `DB_OWNER_PASSWORD` | Flyway | Schema owner, runs migrations (DDL) |
| `DB_APP_USER` / `DB_APP_PASSWORD` | Application | Runtime role: data access only, no DDL |
| `JWT_SECRET` | Backend | Base64, at least 32 bytes once decoded; the app refuses to start otherwise |
| `CORS_ALLOWED_ORIGINS` | Backend | Comma-separated browser origins |
| `KLX_DATA_DIR` | Backend | Folder that holds the official datasets |
| `ANTHROPIC_API_KEY` | Backend (AI) | Optional; without it the deterministic template assistant is used |
| `AI_PROVIDER` | Backend (AI) | `anthropic` (default), `ollama` (local), or `rules` (no AI call) |
| `GROQ_API_KEY` | Backend (online AI) | Optional secret for the opt-in Groq general-chat mode; inject securely into the backend process |

Profiles: default (dev), `demo` (jury demo, API explorer off), `test`.

### Optional local AI

Install Ollama separately and configure its **local-only mode**, disabling cloud features as described in
the [Ollama FAQ](https://docs.ollama.com/faq). Download the local `llama3.2:3b` model with
`ollama pull llama3.2:3b`, then run Ollama on `127.0.0.1:11434` and configure `AI_PROVIDER=ollama`
for the backend process. The application sends authorized, scoped question data only to that loopback
address. The backend and PostgreSQL are still required; an unavailable Ollama or model falls back
to the rule-based answer. The model only rephrases supported, deterministic answers; it does not
provide an MCP server, general chat, verified external course ratings, or new catalogue data.

The assistant supports optional browser voice dictation and message playback when available.
Dictation may send microphone audio to the browser's speech provider; users explicitly start it,
review the editable transcript, stop dictation, and send the message themselves. Browser permission
and a supported browser are required. Playback can be heard by people nearby.
The VS Code integrated browser may deny microphone access or lack a working speech service even
when it exposes the browser API. Open the app in Chrome or Edge, allow microphone access for the
site, and select the spoken language in the app. A no-speech or permission error is shown instead
of sending an empty message.

Conversations are stored per signed-in employee and selected role. Only questions are persisted;
reopening a conversation recalculates answers against current permissions and data, so answers can
change. Users can delete conversations; they expire 90 days after creation and are purged hourly
while the backend is running. Each role can keep up to 50 conversations of 50 questions each.
The default Learning Hub mode does not send conversation questions or app data to an online model
provider: it uses deterministic answers, optionally rephrased by local Ollama.

The separate **Online AI** mode requires an explicit acknowledgement and a backend `GROQ_API_KEY`.
Only the current message is sent to Groq's chat-completions API using `openai/gpt-oss-20b`; no
Learning Hub records, role, page context, or previous messages are sent. Do not enter personal,
confidential, or company information. Online messages and answers are not saved and the model
has no conversational memory. They are unverified and cannot answer from Learning Hub data.
Groq offers a free tier subject to account availability and rate limits; a key and network access
are required. Configure the key through the deployment's secret manager, never in the browser or
source code. Restart the backend after configuring the key. Errors, unavailable configuration,
rejected credentials and rate limits are shown explicitly; verify the backend is running the current
code when the Online AI endpoint is unavailable.

For a pending course or certification request at the manager stage, the direct manager can see a
learning-progress suggestion in Approvals or ask the assistant “Review request R123”. It averages
the latest known progress for each identifiable previous course in the 12 months ending on the
configured reference date, counts completed courses as 100%, and excludes the requested course.
Records without a usable date, course identity or progress are reported as incomplete; future and
out-of-window records are excluded. Course identities use the catalogue ID or the provider's content
ID, without guessing matches between them. Missing dates are counted before checking the window;
other incomplete records are counted only within it. Each incomplete record is counted once, in
date, identity, then progress order. Same-day ties use the highest activity ID. The displayed average is truncated to two decimal places;
the 80% threshold uses the unrounded average. At least one course is needed to suggest approval;
otherwise, or below 80%, further review is suggested, not rejection. This is not a performance
rating and does not assess budget, relevance or other factors. The manager decides manually; request
reviews are not sent to any AI model.

The database integration test `AssistantConversationJdbcIT` runs only when
`ASSISTANT_TEST_DATABASE_URL` and `ASSISTANT_TEST_DATABASE_PASSWORD` point to an isolated disposable
local PostgreSQL database named `assistant_history_test`, with a `hub_test` owner and `currentSchema=hub`.
It runs migrations and deletes test data; never point it at a shared or production database.

## Repository layout

```
backend/              Spring Boot application (package pt.klx.learninghub, one package per module)
  src/main/resources/db/migration/   Flyway migrations
frontend/             Angular application
  src/styles/         Design tokens and base styles (DESIGN_SYSTEM.md §4)
  public/i18n/        en.json, fr.json, pt.json
infra/db/init/        One-time database role setup (least privilege)
scripts/              Developer scripts
documentation/        Analysis, architecture, ADRs, security, tests, design system, plan
outputs/baseline/     Baseline outputs kept for comparison (other outputs are git-ignored)
```

## Acceptance test evidence (AT16)

The test execution report template is in [TEST_STRATEGY.md](documentation/TEST_STRATEGY.md).
Store generated evidence under `outputs/`; only `outputs/baseline/` is committed.

Hello!
