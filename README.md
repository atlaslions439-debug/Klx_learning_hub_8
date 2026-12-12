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

Profiles: default (dev), `demo` (jury demo, API explorer off), `test`.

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
