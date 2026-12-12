# KLX Learning Hub — Deployment Guide

## Prerequisites

- Java 21 (JDK)
- Node.js 22 (with npm)
- PostgreSQL 16
- Docker and Docker Compose (for containerized deployment)

## Quick Start (Docker Compose)

```bash
cd klx-learning-hub
docker compose up -d
```

This starts:
- **PostgreSQL 16** on port 5432 (user: `klx`, password: `klx`, database: `klx`)
- **Backend** (Spring Boot) on port 8080
- **Frontend** (Angular) on port 4200, proxying `/api` to the backend

## Manual Deployment

### 1. Database

```bash
# Create the database
psql -U postgres -c "CREATE USER klx WITH PASSWORD 'klx';"
psql -U postgres -c "CREATE DATABASE klx OWNER klx;"
```

Flyway migrations run automatically on backend startup.

### 2. Backend

```bash
cd backend

# Build
./mvnw clean package -DskipTests

# Run
java -jar target/learning-hub-0.0.1-SNAPSHOT.jar \
  --spring.datasource.url=jdbc:postgresql://localhost:5432/klx \
  --spring.datasource.username=klx \
  --spring.datasource.password=klx
```

**Environment variables:**
- `SPRING_DATASOURCE_URL` — JDBC URL (default: `jdbc:postgresql://localhost:5432/klx`)
- `SPRING_DATASOURCE_USERNAME` — DB user (default: `klx`)
- `SPRING_DATASOURCE_PASSWORD` — DB password (default: `klx`)
- `KLX_AI_ANTHROPIC_API_KEY` — Optional Claude API key for AI phrasing (omit for rule-based fallback)

The backend:
- Runs Flyway migrations on startup (creates all tables)
- Loads seed data from `src/main/resources/data/` on first run
- Serves the REST API on port 8080

### 3. Frontend

```bash
cd frontend

# Install dependencies
npm ci

# Build for production
npx ng build

# Serve (the dist output is in dist/frontend/browser/)
npx serve dist/frontend/browser/ -l 4200
```

**Production proxy:** Configure your reverse proxy (nginx, Caddy) to:
- Serve static files from the Angular build output
- Proxy `/api/*` requests to `http://backend:8080/api/*`

### Example nginx config

```nginx
server {
    listen 80;
    server_name klx.example.com;

    location /api/ {
        proxy_pass http://localhost:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
    }

    location / {
        root /var/www/klx/browser;
        try_files $uri $uri/ /index.html;
    }
}
```

## Authentication

This is a hackathon demo application using demo sessions (no passwords):

- POST `/api/v1/auth/login` with `{"email": "...", "role": "EMPLOYEE|MANAGER|TRAINING|FINANCE"}`
- Returns a JWT (HS256, 15-minute TTL, 8-hour absolute cap)
- Token is kept in memory only (page reload requires re-login)

**Demo accounts:**
- Employee: `adriana.esteves.00279@example.invalid`
- Manager: `adriana.ramos.01875@example.invalid`
- Training: `pedro.almeida.luar.00030@example.invalid`
- Finance: `pedro.almeida.luar.00030@example.invalid`

## AI Configuration

The AI copilot works in two modes:
1. **Rule-based (default):** Deterministic keyword-based intent classification with template answers. No API key needed.
2. **AI-enhanced:** Set `KLX_AI_ANTHROPIC_API_KEY` to enable Claude phrasing. The AI may only rephrase rule-based answers; output is validated against the computed facts.

## Running Tests

```bash
# Backend unit tests
cd backend && ./mvnw test

# Frontend tests
cd frontend && npx vitest run
```

## Security Notes

- All data access is server-side scope-filtered (ScopeResolver)
- Frontend route guards and hidden buttons are UI convenience, not security controls
- JWT tokens use HS256 with a random 256-bit key generated at startup
- No credentials, secrets, or participant data should be committed to Git
- The `Hackathon KLX 2026 Quick access` document contains credentials and must never be committed
