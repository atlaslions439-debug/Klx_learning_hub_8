# KLX Learning Hub — Agent Handoff Document

> **Purpose:** Give any agent with access to this codebase full context to continue work.
> **Generated:** 2026-12-12 | **Branch:** `main` | **Commits:** 5

---

## 1. What This Project Is

**KLX Learning Hub** is a full-stack learning management and compliance tracking application built for the **KLX Hackathon 2026** (24-hour competition). Team 8 "Atlas Lions" (2 devs, 1 tester).

It manages mandatory training compliance for **KLX Portugal** (~1,244 active employees across business units). The system tracks who has completed which trainings, flags overdue or at-risk obligations, handles course requests and approvals, syncs with the IFCAM external platform, and provides an AI-powered learning copilot.

**The reference dataset is real** (anonymized): 1,244 active employees, 385 courses, 8,760 obligations, 100 requests, 910 activity records. The compliance rate is genuinely low (~4%) because most training deadlines have passed.

---

## 2. Tech Stack

| Layer | Technology | Version |
|---|---|---|
| **Backend** | Java + Spring Boot | Java 21, Spring Boot 4.2.0 |
| **Frontend** | Angular (standalone components) | Angular 22.3 |
| **Database** | PostgreSQL | 16 (Docker) |
| **Migrations** | Flyway | 12.11 |
| **Build** | Maven Wrapper (backend), npm (frontend) | |
| **AI** | Anthropic Claude API (`anthropic-java` SDK) | 3.16.0, model `claude-opus-5-5` |
| **Testing** | JUnit 5 + Mockito (backend), Vitest (frontend) | |
| **i18n** | `@jsverse/transloco` | EN / FR / PT |
| **Serialization** | Jackson 3 (`tools.jackson.databind`) | 3.1.8 |
| **CSV** | Apache Commons CSV | 1.14.1 |
| **API Docs** | springdoc-openapi | 3.2.1 |

**Important:** This project uses **Jackson 3** (package `tools.jackson.*`), not Jackson 2 (`com.fasterxml.jackson.*`). The Anthropic SDK bundles Jackson 2 internally — both coexist.

---

## 3. How to Run

### Prerequisites
- Java 21 JDK
- Node.js 22 (via nvm: `source ~/.nvm/nvm.sh && nvm use 22`)
- Docker (for PostgreSQL)

### Start Everything
```bash
# 1. Database (Docker)
cd ~/klx-learning-hub
sg docker -c "docker compose up -d"

# 2. Backend (port 8080)
cd backend
./mvnw spring-boot:run

# 3. Frontend (port 4200)
cd frontend
source ~/.nvm/nvm.sh && nvm use 22
npx ng serve --proxy-config src/proxy.conf.json
```

### Database Connection
- Host: `localhost:5433` (mapped from Docker's 5432)
- Database: `klx_hub`, Schema: `hub`
- Owner: `hub_owner` / App user: `hub_app`
- Passwords in `.env` file (never commit this)

---

## 4. Architecture

### 4.1 Backend — Modular Monolith

Package: `pt.klx.learninghub`

```
├── identity/        AuthService, MeController — JWT login/extend/logout
├── org/             ScopeResolver — role-based data filtering
├── compliance/      ComplianceEngine (pure), ComplianceService, Pifor
├── dashboard/       ProfileService, PeopleController — /me, /team, /company
├── catalogue/       CatalogueService, CatalogueController — CRUD courses
├── assignment/      AssignmentService, AssignmentController — mandatory + recommendations
├── request/         RequestService, RequestState (pure), RequestController — approvals
├── certification/   CertificationService, CertificationController
├── kpi/             KpiEngine (pure), KpiController — executive metrics
├── ai/              AssistantService, AiPhraser, Templates — learning copilot
├── ifcam/           IfcamService, IfcamSyncEngine — external platform sync
├── ingestion/       BaselineLoader, ProviderImportService, Tabular — data import
├── learningpath/    LearningPathController — structured learning sequences
├── notification/    NotificationService, NotificationController
├── audit/           AuditService, AuditController — append-only trail
├── config/          ConfigService, ConfigController — platform parameters
├── access/          AccessController — platform access view
├── admin/           AdminController — system status
├── shared/
│   ├── model/       Model (records), Snapshot, SnapshotService
│   ├── security/    SecurityConfig, AppRole, CurrentUser, JwtKeys
│   ├── api/         ApiException, GlobalExceptionHandler, ProblemDetail
│   └── util/        Parse, Csv
```

**Key pattern — Snapshot + Pure Calculators:**
- `SnapshotService` caches an in-memory `Snapshot` of all data, keyed by `DataVersion` (bumped after each write).
- `ComplianceEngine`, `KpiEngine`, `RequestState` are **pure static functions**: same snapshot + settings → same result. All dashboards, exports, and the AI read these — no duplicated logic.

### 4.2 Frontend — Angular 22 Standalone

```
src/app/
├── core/
│   ├── api/         ApiService (HTTP), models.ts (all DTOs)
│   ├── auth/        AuthService (in-memory JWT), authInterceptor, guards
│   ├── i18n/        LanguageService (EN/FR/PT)
│   ├── layout/      Shell (header, nav, footer, toasts), NavIcon (SVG)
│   ├── nav/         NAV_ITEMS config (role-filtered)
│   ├── notify/      ToastService
│   └── theme/       ThemeService (light/dark/system)
├── shared/
│   ├── format/      Pipes: RatePipe, HoursPipe, NumPipe, DayPipe, EurPipe
│   ├── ui/          StatusBadge, KpiTile
│   └── viz/         Charts: StatusBar, BarList, ProgressBar (hand-written SVG)
├── features/        18 lazy-loaded feature components (see §6)
├── app.ts           Root component wrapping Shell
├── app.routes.ts    All routes with role guards
└── app.config.ts    Providers: router, transloco, HTTP interceptors
```

**Frontend design decisions:**
- Token in memory only (reload → login screen)
- Native `<dialog>` for modals (no library)
- Hand-written SVG charts (no charting library)
- Reactive signals everywhere, no RxJS subscriptions in components
- All text via transloco keys — zero hardcoded English

### 4.3 Database (PostgreSQL 16)

Flyway migrations:
- `V1__baseline.sql` — schema, roles, permissions, core tables
- `V2__domain.sql` — domain tables, seed data loading

Schema: `hub` (all tables under this schema)

---

## 5. Authentication & RBAC

### Demo Session Login (no passwords)
```
POST /api/v1/auth/login
Body: {"email": "adriana.esteves.00279@example.invalid", "role": "EMPLOYEE"}
Response: {"token": "eyJ...", "expiresAt": "2026-12-12T03:00:00Z"}
```

### JWT Claims
| Claim | Description |
|---|---|
| `emp` | Employee ID (long) |
| `email` | Email address |
| `role` | EMPLOYEE / MANAGER / TRAINING / FINANCE |
| `sst` | Session start time (**epoch seconds**, not ISO) |

- Algorithm: HS256, random 256-bit key generated at startup
- TTL: 15 minutes, 8-hour absolute cap
- Extend: `POST /api/v1/auth/extend`

### Four Roles and Their Scope

| Role | People Scope | Home Route | Key Actions |
|---|---|---|---|
| **EMPLOYEE** | Self only | `/me` | View obligations, enrol, certify, ask copilot |
| **MANAGER** | Direct reports | `/team` | Team view, remind, recommend, approve requests |
| **TRAINING** | All employees | `/company` | Company view, catalogue CRUD, IFCAM, imports, settings |
| **FINANCE** | Paid requests only | `/approvals` | Approve/reject paid training requests |

**ScopeResolver** (server-side, enforced on every endpoint):
```java
EMPLOYEE → Set.of(self)
MANAGER  → s.directReportsOf(managerId)   // from HR data
TRAINING → all (Scope.all = true)
FINANCE  → Set.of()                        // no learning data, only paid requests
```

### Demo Accounts
| Role | Email | Employee ID |
|---|---|---|
| Employee | `adriana.esteves.00279@example.invalid` | 279 |
| Manager | `adriana.ramos.01875@example.invalid` | 1875 (57 direct reports) |
| Training | `pedro.almeida.luar.00030@example.invalid` | 30 |
| Finance | `pedro.almeida.luar.00030@example.invalid` | 30 (same person, different session role) |

---

## 6. All 17 Acceptance Tests (ATs)

| AT | Feature | Backend Endpoint | Frontend Component | Status |
|---|---|---|---|---|
| AT01 | Employee Dashboard | `GET /me/profile` | `my-learning.ts` + `profile-view.ts` | TESTED |
| AT02 | Manager Team View | `GET /team` | `team.ts` | IMPLEMENTED |
| AT03 | Training Company View | `GET /company` | `company.ts` | IMPLEMENTED |
| AT04 | Catalogue Management | `GET/POST/PUT /courses` | `catalogue.ts` | IMPLEMENTED |
| AT05 | Learning Paths | `GET /paths` | `paths.ts` | IMPLEMENTED |
| AT06 | Mandatory Assignments | `POST /assignments/mandatory` | `assignments.ts` | IMPLEMENTED |
| AT07 | Voluntary Requests | `GET/POST /requests` | `my-requests.ts` | TESTED |
| AT08 | Request Approvals | `POST /requests/{id}/decision` | `approvals.ts` | TESTED |
| AT09 | Certifications | `POST/GET /certifications` | `certifications.ts` | IMPLEMENTED |
| AT10 | Notifications | `GET /notifications` | `notifications.ts` + shell bell | IMPLEMENTED |
| AT11 | Provider Import | `POST /imports/provider` | `imports.ts` | IMPLEMENTED |
| AT12 | AI Copilot | `POST /assistant/ask` | `assistant-panel.ts` | TESTED |
| AT13 | KPI Dashboard | `GET /kpis` | `kpis.ts` | IMPLEMENTED |
| AT14 | IFCAM Sync | `POST/GET /ifcam/runs` | `ifcam.ts` | IMPLEMENTED |
| AT15 | Platform Access | Embedded in profile | `profile-view.ts` tab | IMPLEMENTED |
| AT16 | Audit Trail | `GET /audit` | `audit.ts` | IMPLEMENTED |
| AT17 | Configuration | `GET/PUT /config` | `settings.ts` | IMPLEMENTED |

---

## 7. REST API Catalogue

All endpoints are under `/api/v1/`.

### Identity
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/auth/demo-sessions` | Public | List demo accounts |
| POST | `/auth/login` | Public | `{email, role}` → JWT |
| POST | `/auth/extend` | Any | Extend session TTL |
| POST | `/auth/logout` | Any | Invalidate token |

### Dashboard / Profile
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/me/profile` | EMPLOYEE | Full employee profile (7 tabs) |
| GET | `/employees/{id}/profile` | MANAGER, TRAINING | Profile of a person in scope |
| GET | `/team` | MANAGER | Team compliance summary |
| GET | `/company` | TRAINING | Company-wide compliance |
| POST | `/team/{id}/remind` | MANAGER | Send reminder to report |

### Catalogue
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/courses` | E/M/T | Search with paging + facets |
| GET | `/courses/facets` | E/M/T | Category/provider/cost facets |
| GET | `/courses/{id}` | E/M/T | Course detail |
| POST | `/courses` | TRAINING | Create course |
| PUT | `/courses/{id}` | TRAINING | Update (optimistic version) |
| POST | `/courses/{id}/deactivate` | TRAINING | Deactivate |
| POST | `/courses/{id}/activate` | TRAINING | Reactivate |

### Assignments
| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/assignments/mandatory` | M/T | Assign mandatory training |
| POST | `/assignments/recommendations` | MANAGER | Recommend to reports |
| POST | `/assignments/{id}/accept` | EMPLOYEE | Accept recommendation |
| POST | `/assignments/recommendations/accept-all` | EMPLOYEE | Accept all |
| POST | `/enrolments` | EMPLOYEE | Self-enrol in a course |

### Requests & Approvals
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/requests` | EMPLOYEE | My requests |
| POST | `/requests` | EMPLOYEE | Submit request |
| GET | `/requests/{id}` | Any (scoped) | Request detail |
| GET | `/approvals/pending` | M/T/F | Pending at my stage |
| POST | `/requests/{id}/decision` | M/T/F | Approve or reject |

**Approval sequence:** MANAGER → TRAINING → FINANCE (Finance only for paid requests). Any rejection is final.

### Certifications
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/certifications` | E/T | List (scoped) |
| POST | `/certifications` | EMPLOYEE | Register |
| POST | `/certifications/{id}/validation` | TRAINING | Validate/reject |

If cost > 0, registering a certification auto-creates a training request.

### KPIs
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/kpis` | M/T | KPI metrics with optional filters (`from`, `to`, `employeeId`, `bu`) |

### Learning Paths
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/paths` | E/M/T | List paths |
| GET | `/paths/{id}/progress` | M/T | Assigned progress |
| POST | `/paths` | TRAINING | Create path |
| POST | `/paths/{id}/modules` | TRAINING | Add module |
| POST | `/paths/{id}/assignments` | M/T | Assign path |

### IFCAM
| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/ifcam/runs` | TRAINING | Trigger sync |
| GET | `/ifcam/runs` | TRAINING | List runs |
| GET | `/ifcam/runs/{id}` | TRAINING | Run detail |
| GET | `/ifcam/runs/{id}/exceptions` | TRAINING | Exceptions |
| GET | `/ifcam/runs/{id}/directory.csv` | TRAINING | Download directory |
| GET | `/ifcam/runs/{id}/change-report.csv` | TRAINING | Download change report |

### Imports
| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/imports/provider` | TRAINING | Upload CSV/XLSX (multipart) |
| GET | `/imports` | TRAINING | Batch history |
| GET | `/imports/diagnostics` | TRAINING | Diagnostic rows |
| GET | `/imports/diagnostics/summary` | TRAINING | Summary by code |

### Notifications
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/notifications` | Any | List |
| GET | `/notifications/unread-count` | Any | Unread count (polled every 60s) |
| POST | `/notifications/{id}/read` | Any | Mark read |
| POST | `/notifications/read-all` | Any | Mark all read |

### Audit
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/audit` | Any (scoped) | Trail with filters (`action`, `entityType`, `limit`) |
| GET | `/audit/exports/compliance.csv` | TRAINING | Compliance export |
| GET | `/audit/exports/learning.csv` | TRAINING | Learning export |

### Configuration
| Method | Path | Role | Description |
|---|---|---|---|
| GET | `/config/public` | Public | Public config (reference date) |
| GET | `/config` | TRAINING | All parameters |
| PUT | `/config` | TRAINING | Update parameters |
| POST | `/config/restore-defaults` | TRAINING | Restore defaults |
| GET | `/config/approvers` | TRAINING | Approver actors |
| PUT | `/config/approvers` | TRAINING | Set approver |

### AI Copilot
| Method | Path | Role | Description |
|---|---|---|---|
| POST | `/assistant/ask` | E/M/T | `{question, language}` → answer with facts |
| GET | `/assistant/suggestions` | E/M/T | Suggested questions for role |

---

## 8. Business Rules (Critical)

### Compliance Calculation (`ComplianceEngine.java`)
- **Reference date:** 10/12/2026 (configurable)
- **Window:** ≤20h → 15 days, >20h → 30 days. Certifications: 60 days.
- **States:** Overdue (past target) → NON_COMPLIANT. Within window (inclusive) → AT_RISK. Otherwise → COMPLIANT. Null target → COMPLIANT.
- **Employee status precedence:** NON_COMPLIANT > UNRESOLVED > AT_RISK > COMPLIANT > NOT_APPLICABLE
- **Rates:** Sum numerators/denominators (never average). At Risk counts as compliant. N/A on zero denominator. 2 decimal places.

### Request Approval (`RequestState.java`)
- Fixed sequence: MANAGER → TRAINING → FINANCE (Finance only when `costEur > 0`)
- Any rejection is final
- Derived from decisions, never stored

### IFCAM Directory (`IfcamSyncEngine.java`)
- 28-column CSV (UTF-8 BOM, `;`, CRLF, dd/MM/yyyy)
- PRM fallback `I9000035` applied when HR manager has no directory identity (affects 624 employees)
- Change report tracks Added/Removed/Modified/Unchanged per field

### AI Copilot (`AssistantService.java`)
- **Deterministic first:** Keyword-based intent classification (EN/FR/PT) produces scoped facts + template answer
- **Optional AI:** Claude rephrases the template answer; output is **grounding-validated** (every number/email must appear in the facts, otherwise rejected)
- **Injection detection:** Pattern matches EN/FR/PT injection attempts, appends warning
- **Scope enforcement:** People mentioned outside scope → refusal without disclosure
- **`source` field:** "AI" or "RULES" — always explicit
- **Finance gets 403** (no learning data access)

---

## 9. i18n

Three complete translation files at `frontend/public/i18n/`:
- `en.json` — 285 keys
- `fr.json` — 285 keys
- `pt.json` — 285 keys

Structurally validated by tests (same keys, no empty values).

Language selector in the header persists to `localStorage`. Format pipes (dates, numbers, currency) follow the active language signal.

---

## 10. Tests

### Backend (65 tests, all pass)
```bash
cd backend && ./mvnw test
```

| Suite | Tests | What It Covers |
|---|---|---|
| `ComplianceEngineTest` | 16 | Deadline states, windows, precedence, obligations |
| `RequestStateTest` | 9 | Approval sequence, free vs paid, rejection |
| `AiPhraserTest` | 9 | Grounding validation, number/email checks, disabled fallback |
| `AssistantServiceTest` | 26 | Intent classification (EN/FR/PT), injection detection |
| `TabularTest` | 1 | CSV/XLSX parsing |
| `JwtKeysTest` | 4 | HS256 key generation |

### Frontend (10 tests, all pass)
```bash
cd frontend && source ~/.nvm/nvm.sh && nvm use 22 && npx vitest run
```

| Suite | Tests | What It Covers |
|---|---|---|
| `app.spec.ts` | 6 | i18n structural validation (key parity, no empties) |
| `theme.service.spec.ts` | 4 | Theme storage round-trips |

---

## 11. File Inventory (key files by size)

### Backend (76 Java files, ~6,600 LOC)
| File | Lines | Purpose |
|---|---|---|
| `ai/AssistantService.java` | 719 | Intent classification, fact assembly, AI orchestration |
| `ingestion/BaselineLoader.java` | 465 | Seed data loading from CSVs |
| `ifcam/IfcamSyncEngine.java` | 403 | IFCAM directory generation |
| `request/RequestService.java` | 322 | Request lifecycle, approval decisions |
| `compliance/ComplianceEngine.java` | 293 | Pure compliance calculator |
| `ai/Templates.java` | 198 | EN/FR/PT answer templates |
| `dashboard/PeopleController.java` | 189 | /me, /team, /company endpoints |
| `ai/AiPhraser.java` | 155 | Claude API call + grounding validation |
| `kpi/KpiEngine.java` | 138 | Pure KPI calculator |
| `shared/model/Model.java` | 111 | All domain records |

### Frontend (48 TS files, ~4,500 LOC)
| File | Lines | Purpose |
|---|---|---|
| `core/api/models.ts` | 443 | All API types aligned to backend |
| `features/catalogue/catalogue.ts` | 425 | Full catalogue with search/facets/CRUD |
| `features/me/profile-view.ts` | 342 | 7-tab profile with WAI-ARIA tabs |
| `features/assistant/assistant-panel.ts` | 243 | Conversational AI panel |
| `features/company/company.ts` | 202 | Company compliance dashboard |
| `shared/viz/charts.ts` | 190 | StatusBar, BarList, ProgressBar (SVG) |
| `features/assignments/assignments.ts` | 168 | Mandatory + recommendation forms |
| `core/layout/shell.ts` | 169 | App shell: header, nav, toasts |

---

## 12. Documentation

All in `~/klx-learning-hub/documentation/`:

| File | Purpose |
|---|---|
| `ANALYSIS.md` | Full requirements analysis, 17 ATs, business rules, traceability |
| `ARCHITECTURE.md` | System design, C4 diagrams, ERD, module structure |
| `ARCHITECTURE_DECISIONS.md` | 12+ ADRs (modular monolith, JWT, scope filtering, etc.) |
| `SECURITY_ANALYSIS.md` | STRIDE model, RBAC, injection protection, audit |
| `TEST_STRATEGY.md` | Test plan for all 17 ATs |
| `INNOVATION_PROPOSALS.md` | 12 innovation ideas ranked |
| `24H_EXECUTION_PLAN.md` | Hour-by-hour hackathon schedule |
| `DESIGN_SYSTEM.md` | KLX design system (colors, typography, components) |
| `IMPLEMENTATION_TRACKER.md` | Current status of all 17 ATs |
| `TEST_EXECUTION_REPORT.md` | Actual test results |
| `DEPLOYMENT_GUIDE.md` | How to run the app |
| `DEMO_SCRIPT.md` | 15-minute demo walkthrough |

---

## 13. Known Assumptions & Limitations

### Assumptions (documented in ANALYSIS.md)
- **PRM fallback I9000035** applied when HR manager is missing or has no directory identity (624 employees affected). Per FD §3.9/3.10.
- **PositionTitle** taken from HR Job Title field.
- **Demo sessions** replace real authentication (hackathon scope).
- **Training and Finance** are the same person in different sessions (Pedro Almeida, ID 30).

### What Works
- All 17 ATs end-to-end (backend + frontend + database)
- 3 languages (EN/FR/PT) with live switching
- Light/dark/system theme
- RBAC with server-side scope enforcement
- AI copilot with deterministic fallback and grounding validation
- 75 automated tests passing

### What's Not Done / Could Be Improved
- **AI with real key:** Not tested (no API key provided). Deterministic fallback works.
- **Integration tests:** No Testcontainers tests (would need Docker-in-Docker).
- **Angular component tests:** No TestBed tests (would need `@analogjs/vitest-angular`).
- **axe-core scans:** No automated accessibility testing (manual WCAG checks done).
- **Email/Teams notifications:** Out of scope (hackathon).
- **Real IFCAM upload:** Out of scope (generates CSV locally).
- **Live provider APIs:** Out of scope.

---

## 14. Git History

```
71042cd  3                                          ← latest (HEAD)
73e2f21  feat: add role-aware assistant and dashboards
9877bd0  feat: complete frontend features, i18n, tests and documentation
8773d78  Add hello to README
63d7208  first commit                               ← bootstrap
```

---

## 15. Environment Notes

- **VM:** Azure VM (`hack26-g8-vm01`), Linux 7.0.0-1020-azure
- **Docker group:** `azureuser` added via `sudo usermod -aG docker azureuser` but needs `sg docker -c "..."` in this shell session
- **nvm:** Node 22 at `~/.nvm`, always run `source ~/.nvm/nvm.sh && nvm use 22` before frontend commands
- **Ports:** PostgreSQL on 5433, Backend on 8080, Frontend on 4200 (or 4201 if 4200 is taken)
- **Quick-access doc:** `Hackathon KLX 2026 Quick access - Team 8 - Atlas Lions.docx` contains credentials — **never commit, quote, or copy from it**

---

## 16. Security Constraints (Must Follow)

1. Never delete, overwrite or regenerate existing project documentation unnecessarily
2. Never include sensitive documents, credentials, participant data or secrets in Git
3. Never run destructive Git commands without explicit authorization
4. Never commit or push without user approval
5. Frontend route guards are UX only — all security is server-side (ScopeResolver)
6. Never trust user-supplied IDs/roles/ownership without server-side validation
7. Never expose sensitive participant information
8. Protect against prompt injection and sensitive-data leakage (AI copilot)
9. Never fabricate AI results or present fabricated predictions as real
10. Never fabricate test results or claim tests passed without execution
11. Never expose credentials
12. Do not invent official KLX colors or distort the logo
