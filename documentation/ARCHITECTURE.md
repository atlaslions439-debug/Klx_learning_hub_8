# KLX Learning Hub — Software Architecture

> Companion documents: ANALYSIS.md (rules referenced as §6.x), ARCHITECTURE_DECISIONS.md (ADR-xx), SECURITY_ANALYSIS.md.
> Scope: architecture only. No code, schemas or dependencies are created in this phase.

---

## 1. Architectural drivers

| Driver | Consequence |
|---|---|
| Outputs are compared **exactly** with private golden files | Pure, deterministic, unit-testable rule functions; no wall-clock time (always the **reference date** parameter); stable ordering everywhere |
| Baseline protocol (initialize → snapshot → isolated test → restore) | Snapshot/restore built in from hour 1 (ADR-06) |
| Security is a primary evaluation axis; RBAC must also cover AI | One server-side **scope resolver** used by every query, including AI tools (ADR-04, ADR-09) |
| 24 h, 2 developers | **Modular monolith**, one deployable, one DB, no message broker (ADR-01) |
| Mandatory AI that must agree with dashboards | AI never computes numbers; it calls the same services as the dashboards (ADR-09) |
| 17 mandatory areas | Thin vertical slices per area over a shared rules core |

---

## 2. High-level architecture

```mermaid
flowchart LR
  subgraph Client
    A[Angular SPA<br/>role-aware UI]
  end
  subgraph Server["Spring Boot 3 / Java 21 — modular monolith"]
    SEC[Security filter chain<br/>JWT • role • rate limit]
    API[REST controllers<br/>DTO validation]
    SVC[Application services<br/>scope + workflow checks]
    RULES[Rules core<br/>compliance • KPI • IFCAM • paths]
    ING[Ingestion<br/>parsers • identity resolver]
    AI[AI orchestrator<br/>scoped tools • validator]
    AUD[Audit & notifications]
  end
  DB[(PostgreSQL 16)]
  LLM[[Claude API<br/>optional]]
  FILES[/Dataset files<br/>CSV • XLSX/]
  OUT[/IFCAM CSV<br/>Change Report • exports/]

  A -- HTTPS JSON + Bearer JWT --> SEC --> API --> SVC
  SVC --> RULES
  SVC --> ING
  SVC --> AI
  SVC --> AUD
  RULES --> DB
  ING --> DB
  AUD --> DB
  AI -- tool calls --> SVC
  AI -- minimized, scoped context --> LLM
  FILES --> ING
  SVC --> OUT
```

**Style**: layered modular monolith (controller → application service → domain/rules → repository).
- Modules communicate through public service interfaces and Spring application events, never through each other's repositories.
- PostgreSQL is the only state store. The Claude API is the only external dependency, and it is optional (deterministic fallback, ADR-10).

---

## 3. Backend modules

Package root: `pt.klx.learninghub`. Each module is one package with `api` (controllers + DTOs), `app` (services), `domain` (entities, rules) and `infra` (repositories, adapters).

| Module | Responsibility | Key components | AT |
|---|---|---|---|
| `identity` | Demo login, sessions, JWT, app roles, lockout | `AuthController`, `TokenService`, `RoleSelectionService`, `LoginAttemptService` | AT15 |
| `org` | Employees, current HR state, hierarchy, BU resolution, movements, identity aliases | `EmployeeService`, `HierarchyService`, `ScopeResolver`, `BuResolver`, `MovementService`, `IdentityResolver` | all |
| `catalogue` | Courses CRUD/deactivate/search | `CourseService`, `CourseSearchSpec` | AT10 |
| `assignment` | Mandatory assignments (bulk/individual), recommendations, voluntary enrolment | `AssignmentService`, `BulkSelectorResolver`, `RecommendationService`, `EnrolmentService` | AT01 |
| `request` | Training/certification requests, staged approvals, approver config | `RequestService`, `ApprovalWorkflow` (state derivation), `ApproverConfigService` | AT09 |
| `certification` | Registration, validation, renewal chain | `CertificationService`, `RenewalChainResolver` | AT08 |
| `ingestion` | Provider/complementary imports, diagnostics, provenance | `ImportService`, `IfcamActivityParser`, `LinkedInParser`, `PluralsightParser`, `SupplementaryParser`, `HrWorkbookReader`, `DiagnosticsService` | AT02 |
| `compliance` | Obligation building + status calculation + rates | `ObligationBuilder`, `PiforRuleEngine`, `ComplianceCalculator` (pure), `ComplianceRecalcService` | AT04 |
| `kpi` | KPI dictionary, dimensions, lineage | `KpiCalculator` (pure), `KpiQueryService` | AT13 |
| `learningpath` | Paths, modules, progress | `PathProgressCalculator` (pure) | AT17 |
| `access` | Platform association vs entitlement | `PlatformAccessService` | AT11 |
| `ifcam` | Directory normalization, sync, manager graph, CSV, Change Report | `PreviousDirectoryNormalizer`, `DirectorySyncEngine` (pure), `ManagerGraphValidator`, `IfcamCsvWriter`, `ChangeReportWriter` | AT03 |
| `notification` | In-app notifications, dedup, transitions, reminders | `NotificationService`, `TransitionDetector`, `ReminderService` | AT06 |
| `config` | Versioned parameters, defaults restore | `ParameterService`, `Parameters` (typed snapshot) | AT05 |
| `audit` | Append-only audit trail, lineage queries, scoped exports | `AuditService`, `ExportService` | AT14 |
| `ai` | Assistant + executive insights | `AiOrchestrator`, `IntentRouter`, `ScopedToolRegistry`, `AiProvider` (`ClaudeProvider`, `TemplateProvider`), `GroundingValidator`, `PromptGuard` | AT12, AT13 |
| `dashboard` | Read-model composition for people/executive views | `PeopleDashboardService`, `ExecutiveDashboardService` | AT07, AT13 |
| `admin` | Initialization, snapshot/restore, run instructions support | `BaselineInitializer`, `SnapshotService` | AT16 |
| `shared` | Errors, clock (reference date), CSV safety, pagination | `ReferenceDateProvider`, `ProblemDetailsHandler`, `CsvSanitizer` | — |

### 3.1 Module dependency diagram

```mermaid
flowchart TB
  identity --> org
  assignment --> catalogue & org & notification & audit
  request --> catalogue & org & notification & audit & config
  certification --> org & request & notification & audit
  ingestion --> org & catalogue & audit
  compliance --> org & assignment & certification & ingestion & config
  kpi --> compliance & ingestion & request & org
  learningpath --> ingestion & catalogue & org
  access --> ingestion & org
  ifcam --> org & config & audit
  notification --> org
  dashboard --> compliance & kpi & learningpath & access & org
  ai --> dashboard & compliance & kpi & ifcam & catalogue & org & audit
  admin --> ingestion & ifcam & compliance & config
```
Rule: no cycles. `org` and `config` are leaves used by most modules. **`ai` depends only on read services** and never writes business data.

### 3.2 The rules core (single source of truth)
- `ComplianceCalculator`, `KpiCalculator`, `PathProgressCalculator`, `PiforRuleEngine` and `DirectorySyncEngine` are **pure functions**. Their input is (data snapshot, `Parameters`, `referenceDate`) and their output is immutable result objects. They contain no I/O and no `LocalDate.now()`.
- Results are persisted per **calculation run** (`calc_run`), so dashboards, exports and AI read identical numbers and KPI lineage can point to records.
- Recalculation triggers: import completed, assignment/certification/request change, parameter change. The run is synchronous; the data volume (~1.2 k people, ~5 k activities, ~15 k obligations) easily takes under a second.

---

## 4. Frontend architecture

> The visual design, tokens, components, i18n (FR/EN/PT), theming (light/dark/system) and accessibility (WCAG 2.2 AA) are specified in **DESIGN_SYSTEM.md** (§14 gives the detailed Angular structure; ADR-17, ADR-18).

- Angular (standalone components) + TypeScript strict + Angular Router + Reactive Forms.
- **Core**: `AuthService` (token in memory, role), `HttpInterceptor` (Bearer, 401 → login, error toasts), route guards **for UX only**, `RoleDirective` (`*appIfRole`) to hide unauthorized actions.
- **Feature areas** (lazy-loaded routes):

| Route area | Roles | Screens |
|---|---|---|
| `/login` | all | person + role selection (demo) |
| `/me` | Employee | my learning, obligations, recommendations, certifications, platforms, history, requests |
| `/team` | Manager | direct reports, risks, deadlines, reminder, recommend/assign, approvals (stage 1) |
| `/training` | Training | company/BU/employee views, assignments (bulk), catalogue, cert validation, approvals (stage 2), approver config, parameters, imports & diagnostics, IFCAM runs, audit, exports, snapshots |
| `/finance` | Finance | paid approvals (stage 3) |
| `/kpis` | Training, Manager | executive KPIs + AI insights |
| `/assistant` | Employee, Manager, Training | AI chat panel |
| `/notifications` | all | inbox |

- **Shared**: data table (server-side pagination/sort/filter), status badge (Compliant/At Risk/Non-Compliant/Unresolved/Not Applicable/N/A), KPI tile, `AiAnswer` component (labelled "AI-generated", lists the cited facts).
- **State**: services with signals/RxJS. No NgRx (time). The frontend never calculates business values; it formats server values (2 dp rates, 4 dp hours).

---

## 5. Database architecture

### 5.1 Principles
- PostgreSQL 16, schema `hub`. Migrations are versioned (Flyway — created in the implementation phase).
- Surrogate `bigint` identity PKs and **natural business keys with UNIQUE constraints** (CourseID, RequestID, MovementID, ExternalId…) for idempotent seeding.
- Dates as `date`, instants as `timestamptz`, money as `numeric(12,2)`, hours as `numeric(12,6)`, nullable where the source may be missing (**missing ≠ 0**).
- Enumerations as `text` + `CHECK` constraints (readable, migration-friendly).
- Source provenance on every imported row (`source_row_id`).
- Audit is append-only (trigger + grants, see SECURITY_ANALYSIS.md).

### 5.2 Entity-relationship diagram

```mermaid
erDiagram
  EMPLOYEE ||--o{ EMPLOYEE_EMAIL : "has aliases"
  EMPLOYEE ||--o{ EMPLOYEE_BU : "primary/secondary"
  EMPLOYEE }o--o| EMPLOYEE : "manager_id"
  EMPLOYEE ||--o{ CONTRACT_HISTORY : "earlier states"
  EMPLOYEE ||--o{ APP_USER_ROLE : "granted roles"
  MOVEMENT }o--|| EMPLOYEE : "affects"
  COURSE ||--o{ ASSIGNMENT : ""
  EMPLOYEE ||--o{ ASSIGNMENT : ""
  ASSIGNMENT ||--o{ ASSIGNMENT_HISTORY : ""
  EMPLOYEE ||--o{ OBLIGATION : ""
  COURSE ||--o{ OBLIGATION : "training obligation"
  CERTIFICATION ||--o| OBLIGATION : "cert obligation"
  OBLIGATION ||--o{ OBLIGATION_SOURCE : "PIFOR / assignment"
  OBLIGATION ||--o{ COMPLIANCE_RESULT : "per calc run"
  CALC_RUN ||--o{ COMPLIANCE_RESULT : ""
  CALC_RUN ||--o{ EMPLOYEE_STATUS : ""
  EMPLOYEE ||--o{ CERTIFICATION : ""
  CERTIFICATION |o--o| CERTIFICATION : "renews"
  EMPLOYEE ||--o{ TRAINING_REQUEST : ""
  COURSE |o--o{ TRAINING_REQUEST : ""
  TRAINING_REQUEST ||--o{ APPROVAL_DECISION : ""
  IMPORT_RUN ||--o{ SOURCE_ROW : ""
  SOURCE_ROW ||--o| LEARNING_ACTIVITY : "normalized"
  SOURCE_ROW ||--o{ IMPORT_DIAGNOSTIC : ""
  EMPLOYEE |o--o{ LEARNING_ACTIVITY : "resolved (nullable)"
  COURSE |o--o{ LEARNING_ACTIVITY : "mapped (nullable)"
  TRAINING_REQUEST |o--o{ LEARNING_ACTIVITY : "implementation link"
  LEARNING_PATH ||--o{ PATH_MODULE : ""
  COURSE ||--o{ PATH_MODULE : ""
  LEARNING_PATH ||--o{ PATH_ASSIGNMENT : ""
  EMPLOYEE ||--o{ PATH_ASSIGNMENT : ""
  EMPLOYEE ||--o{ PLATFORM_ACCESS : ""
  IFCAM_RUN ||--o{ IFCAM_DIRECTORY_ROW : ""
  IFCAM_RUN ||--o{ IFCAM_CHANGE : ""
  IFCAM_RUN ||--o{ IFCAM_EXCEPTION : ""
  EMPLOYEE ||--o{ NOTIFICATION : "recipient"
  PARAMETER ||--o{ PARAMETER_HISTORY : ""
```

### 5.3 Tables (columns abbreviated; constraints are the important part)

| Table | Key columns | Constraints / indexes | Notes |
|---|---|---|---|
| `employee` | id, person_key (canonical email), full_name, employee_type, internal_code, external_code, primary_bu, role, job_title, team, entry_date, internalization_date, leave_date, is_active_flag, manager_email_raw, manager_id, gender, birth_date, ifcam_external_id | UQ(person_key); UQ(ifcam_external_id) where not null; idx(manager_id); idx(primary_bu); CHECK(manager_id ≠ id) | Current state after movements. Active is computed from the ref date, not stored |
| `employee_email` | employee_id, email_norm, kind (KLX/EMAIL/CLIENT/HISTORY/MOVEMENT) | **UQ(email_norm)** ⇒ ambiguous emails are impossible by construction; conflicts go to diagnostics | Identity resolution index |
| `employee_bu` | employee_id, bu, is_primary, ordinal | UQ(employee_id, bu); partial UQ(employee_id) where is_primary | Secondary from `Other BU` |
| `contract_history` | person_key, source_row, raw jsonb | FK employee | Never counted |
| `movement` | movement_id, scenario, effective_date, before jsonb, after jsonb, applied_at | **UQ(movement_id)** | Idempotency |
| `app_user_role` | employee_id, role (EMPLOYEE/MANAGER/TRAINING/FINANCE) | UQ(employee_id, role) | Manager is also derived from hierarchy |
| `user_credential` | employee_id, password_hash, failed_attempts, locked_until | UQ(employee_id) | BCrypt |
| `revoked_token` | jti, expires_at | PK(jti) | Logout denylist |
| `course` | id, course_code (CourseID), provider, provider_content_id, title, description, category, duration_hours, cost_eur, active, external_url | UQ(course_code); UQ(provider, provider_content_id); CHECK(active ⇒ provider & url not null); CHECK(cost_eur ≥ 0); GIN trigram idx(title) | Deactivate only |
| `assignment` | id, assignment_code, employee_id, course_id, type (MANDATORY/RECOMMENDATION/VOLUNTARY), status, assigned_date, target_date, assigned_by, source | CHECK(type ≠ MANDATORY or target_date not null); UQ(assignment_code); idx(employee_id, type) | Recommendation acceptance = status ACCEPTED |
| `assignment_history` | assignment_id, event, actor, at, before, after | — | |
| `obligation` | id, employee_id, kind (TRAINING/CERTIFICATION), course_id, certification_id, target_date, duration_hours_snapshot | UQ(employee_id, course_id) where kind = TRAINING; UQ(certification_id) | Merged, earliest target |
| `obligation_source` | obligation_id, source_type (PIFOR/ASSIGNMENT), source_ref, candidate_target_date | — | Explains the target date (lineage) |
| `certification` | id, cert_code, employee_id, name, issuer, obtained_date, expiry_date, role_relevant, validation_state (PENDING/VALIDATED/REJECTED), evidence_ref (NOT NULL), cost_eur, renews_id, validated_by, validated_at | FK renews_id → certification; CHECK(expiry ≥ obtained); UQ(renews_id) where validated | Renewal chain |
| `training_request` | id, request_code, employee_id, subject_type (COURSE/CERTIFICATION), course_id, certification_id, request_date, cost_eur, currency, duration_hours, justification, cost_centre | UQ(request_code); CHECK(cost_eur ≥ 0); CHECK(currency = 'EUR') | **State is derived**, not stored (or a cached column verified by the workflow) |
| `approval_decision` | id, request_id, sequence (1..3), role, decision, decided_by (nullable for seed), decided_at, comment | **UQ(request_id, sequence)**; CHECK(role matches sequence) | Seeds: decided_by null, provenance SEED |
| `approver_config` | role, employee_id | UQ(role, employee_id) | Training-managed |
| `import_run` | id, provider, file_name, sha256, started_at, actor, rows_read, rows_new, rows_dup, rows_rejected | idx(sha256) | |
| `source_row` | id, import_run_id (first seen), provider, row_number, natural_key, content_hash, raw jsonb | **UQ(provider, content_hash)** ⇒ idempotent re-import | Provenance of everything |
| `learning_activity` | id, source_row_id, provider, provider_content_id, employee_id (nullable), course_id (nullable), request_id (nullable), started_at, last_activity_at, completion_date, progress_pct, observed_hours (nullable), estimated_hours, activity_date, tz_label | UQ(source_row_id); idx(employee_id, course_id); idx(activity_date) | Normalized |
| `import_diagnostic` | source_row_id, severity, code (UNMATCHED_EMAIL, AMBIGUOUS, OUT_OF_RANGE, MISSING_DATE…), message | idx(code) | |
| `learning_path`, `path_module`, `path_assignment` | path_code, module_code, course_id, mandatory, sequence | UQ(path_code, module_code) | |
| `platform_access` | access_code, employee_id, provider, state, renewal_date | UQ(employee_id, provider) | Entitlement only |
| `calc_run` | id, reference_date, parameters_version, started_at, trigger | — | |
| `compliance_result` | calc_run_id, obligation_id, training_status, compliance_status, window_days, late_flag | PK(calc_run_id, obligation_id) | |
| `employee_status` | calc_run_id, employee_id, status, eligibility_diagnostic | PK(calc_run_id, employee_id) | |
| `ifcam_run` | id, run_date, input checksums, previous_dir_sha, actor, status | — | |
| `ifcam_directory_row` | run_id, ordinal, external_id, row jsonb (28 fields) | UQ(run_id, external_id); UQ(run_id, ordinal) | |
| `ifcam_change` | run_id, external_id, action, field, before, after | idx(run_id) | |
| `ifcam_exception` | run_id, external_id, code, detail | — | Quarantine, cycles, fallback… |
| `notification` | id, recipient_id, type, subject_type, subject_id, payload jsonb, dedup_key, created_at, read_at | **UQ(dedup_key)**; idx(recipient_id, read_at) | |
| `parameter` / `parameter_history` | key, value, value_type, version / key, old, new, actor, at | PK(key) | Optimistic lock on version |
| `audit_event` | id, at, actor_id, actor_role, action, entity_type, entity_id, before jsonb, after jsonb, source_row_id, correlation_id, prev_hash, hash | append-only (trigger rejects UPDATE/DELETE); idx(entity_type, entity_id); idx(actor_id) | Optional hash chain (innovation #7) |
| `system_state` | key (INITIALIZED, BASELINE_SNAPSHOT…), value | — | Notification suppression on first load |
| `ai_interaction` | id, actor_id, role, question_hash, intent, tools_called, refused, at | — | No full prompts with PII stored (hash + intent only) |

### 5.4 Migration & initialization strategy
1. Flyway `V1__schema`, `V2__reference_data` (aliases, PIFOR rules, default parameters as data — not hard-coded).
2. `BaselineInitializer` (Training-triggered or CLI profile `init`):
   - load HR → contract history → apply movements (once per MovementID, EffectiveDate ≤ ref) → reference workbooks → catalogue → providers → complementary fixtures;
   - seed certifications **through `CertificationService`** [FD §1.4];
   - compute → set `INITIALIZED=true` (notifications are suppressed until then) → create the baseline snapshot.
3. Snapshot = `pg_dump -Fc` of schema `hub` (or `CREATE DATABASE … TEMPLATE`) + metadata row. Restore = drop & restore. Test copy = a separate DB created from the template (ADR-06).

### 5.5 Data consistency & transactions
- Each import is one transaction per file (all-or-nothing per file, diagnostics included). Rows are upserted with `ON CONFLICT DO NOTHING` on `content_hash`.
- An approval decision runs in one transaction with `SELECT … FOR UPDATE` on the request. Sequence validity is checked inside it, and UQ(request_id, sequence) is the final guard.
- IFCAM run: computed in memory, then persisted in one transaction.
- Recalculation writes a new `calc_run`. Readers use the latest completed run (atomic switch).

---

## 6. API architecture

- REST/JSON under `/api/v1`, documented with springdoc OpenAPI (Swagger UI disabled in the `demo` profile, or protected).
- Errors: RFC 7807 Problem Details (`type`, `title`, `status`, `detail`, `correlationId`). Never stack traces.
- Pagination `?page&size&sort` (size ≤ 200). Filtering via explicit whitelisted params.
- **DTOs only** (records). Request DTOs contain only client-settable fields (anti mass-assignment). Response DTOs are role-shaped (e.g. Finance sees request cost and justification, not learning history).
- Authorization:
  - `@PreAuthorize` for role on every controller method;
  - **scope checks inside services** through `ScopeResolver.assertCanView(employeeId)` / `scopeFilter()`;
  - repositories accept a `Scope` parameter for list queries.

| Group | Endpoints (indicative) | Roles |
|---|---|---|
| Auth | `POST /auth/login` (person, role, password) · `POST /auth/extend` (session extension, WCAG 2.2.1) · `POST /auth/logout` · `GET /auth/me` | public / any |
| Employees | `GET /employees?scope` · `GET /employees/{id}` · `GET /employees/{id}/learning` · `/obligations` · `/history` · `/platforms` | scoped |
| Catalogue | `GET /courses?q&provider&category&active` · `POST /courses` · `PUT /courses/{id}` · `POST /courses/{id}/deactivate` | read: E/M/T; write: T |
| Assignments | `POST /assignments` · `POST /assignments/bulk` · `POST /recommendations` · `POST /recommendations/{id}/accept` · `POST /recommendations/accept-all` · `POST /enrolments` | M (reports), T, E |
| Requests | `POST /requests` · `GET /requests?scope` · `POST /requests/{id}/decisions` · `GET/PUT /approvers` | E, M, T, F |
| Certifications | `POST /certifications` · `POST /certifications/{id}/validate` · `POST /certifications/{id}/reject` · `POST /certifications/{id}/renewals` | E, T |
| Compliance | `GET /compliance/summary?scope&bu&type` · `GET /compliance/employees/{id}` · `GET /compliance/courses/{id}` | scoped |
| KPIs | `GET /kpis?from&to&bu&type&employee` · `GET /kpis/{kpi}/lineage` | T, M (team) |
| Learning paths | `GET /learning-paths` · `GET /learning-paths/{id}/progress?scope` | scoped |
| Imports | `POST /imports/{provider}` (multipart) · `GET /imports` · `GET /imports/{id}/diagnostics` | T |
| IFCAM | `POST /ifcam/runs` · `GET /ifcam/runs/{id}` · `GET /ifcam/runs/{id}/directory.csv` · `GET /ifcam/runs/{id}/change-report.csv` · `GET /ifcam/runs/{id}/exceptions` | T |
| Notifications | `GET /notifications` · `POST /notifications/{id}/read` · `POST /reminders` | own / M, T |
| Parameters | `GET /parameters` · `PUT /parameters/{key}` · `POST /parameters/restore-defaults` | T |
| Audit/exports | `GET /audit?entity&actor&from&to` · `GET /exports/learning.csv?scope` · `GET /exports/compliance.csv?scope` | T; M/E own scope |
| AI | `POST /ai/ask` · `POST /ai/insights` · `POST /ai/catalogue-suggestions` | E, M, T |
| Admin | `POST /admin/initialize` · `POST /admin/snapshots` · `POST /admin/snapshots/{id}/restore` | T (disabled outside demo/test profile) |

---

## 7. Data flows

### 7.1 Import pipeline
```mermaid
flowchart LR
  F[File upload] --> V{Validate<br/>size • ext • magic • header set}
  V -- invalid --> R[Reject + audit]
  V -- ok --> P[Stream parse<br/>Commons CSV / POI]
  P --> H[Row hash + provenance]
  H --> D{Seen hash?}
  D -- yes --> S[Skip as duplicate]
  D -- no --> N[Normalize<br/>dates • hours • progress]
  N --> I{Identity resolve}
  I -- unique --> A[learning_activity]
  I -- none/conflict --> G[diagnostic + historical view]
  A --> C[Recalculate compliance & KPIs]
  C --> T[Detect transitions → notifications if INITIALIZED]
```

### 7.2 Compliance calculation
`ObligationBuilder(active population, PIFOR rules, mapping, assignments, certifications)` → `obligations` → `ComplianceCalculator(obligations, evidence, Parameters, refDate)` → per-obligation results → per-employee status → rates by (training, BU, type) → persisted `calc_run` → read by dashboards, exports and AI.

---

## 8. Key sequence diagrams

### 8.1 Paid request approval (AT09)
```mermaid
sequenceDiagram
  actor E as Employee
  actor M as Manager
  actor T as Training
  actor F as Finance
  participant API
  participant RS as RequestService
  participant SR as ScopeResolver
  participant N as Notifications
  participant AU as Audit
  E->>API: POST /requests {course, cost 450, duration, justification}
  API->>RS: create (requester = token subject)
  RS->>AU: REQUEST_CREATED
  RS->>N: APPROVAL_PENDING → manager
  F->>API: POST /requests/R/decisions {APPROVE}
  API->>RS: decide(stage expected = 3?)
  RS-->>API: 409 STAGE_NOT_REACHED (audited denial)
  M->>API: POST /requests/R/decisions {APPROVE}
  RS->>SR: isDirectReport(M, E)? yes
  RS->>AU: DECISION stage 1
  RS->>N: APPROVAL_PENDING → Training
  T->>API: APPROVE (stage 2) → N: → Finance
  F->>API: APPROVE (stage 3)
  RS->>RS: derive state = Approved
  RS->>N: REQUEST_APPROVED → E
```

### 8.2 IFCAM synchronization (AT03)
```mermaid
sequenceDiagram
  actor T as Training
  participant IS as IfcamService
  participant NZ as PreviousDirectoryNormalizer
  participant ORG as Org/Movements
  participant ENG as DirectorySyncEngine (pure)
  participant MG as ManagerGraphValidator
  participant W as CSV writers
  T->>IS: POST /ifcam/runs {runDate 10/12/2026}
  IS->>NZ: normalize previous directory (renames, defaults) → canonical rows + schema diagnostics
  IS->>ORG: current HR state (movements applied once)
  IS->>ENG: (canonical previous, current persons, structures, PIFOR rules, params)
  ENG->>ENG: classify: existing • new • departed • absent • quarantined
  ENG->>ENG: apply field rules (§6.6), PIFOR, language, presence
  ENG->>MG: resolve managers, fallback, clear invalid, break cycles
  ENG->>ENG: order survivors (original) + additions sorted by ExternalId
  ENG->>ENG: diff normalized business values → Added/Removed/Modified
  IS->>W: directory.csv (BOM ; CRLF dd/MM/yyyy) + change-report.csv (BOM , CRLF)
  IS->>T: run summary + exceptions
```

### 8.3 AI question (AT12)
```mermaid
sequenceDiagram
  actor U as Manager
  participant AI as AiOrchestrator
  participant PG as PromptGuard
  participant IR as IntentRouter
  participant TL as ScopedToolRegistry
  participant SR as ScopeResolver
  participant LLM as AiProvider (Claude | Template)
  participant GV as GroundingValidator
  U->>AI: "Which of my reports are at risk?"
  AI->>PG: classify / flag injection patterns
  AI->>IR: intent = TEAM_AT_RISK (allowed for MANAGER)
  IR->>TL: teamRisk(scope = token principal)
  TL->>SR: scope = direct reports of principal (server-side)
  TL-->>AI: facts JSON (ids, names, statuses, dates) + facts hash
  AI->>LLM: system policy + facts wrapped as <data> + question
  LLM-->>AI: draft answer citing fact ids
  AI->>GV: every number/name/status ∈ facts? no out-of-scope names?
  GV-->>AI: ok (else fall back to the Template answer)
  AI-->>U: answer + "AI-generated" label + cited facts + calc run / ref date
```

---

## 9. Cross-cutting concerns

| Concern | Approach |
|---|---|
| Reference date | `ReferenceDateProvider` reads parameter P01. All "today" logic uses it. Timestamps for audit use the real clock |
| Errors | `@RestControllerAdvice` → Problem Details with a stable `code` field (translated by the SPA; the backend is language-neutral). Business-rule violations ⇒ 409/422; scope ⇒ 403 (or 404 for hidden existence of other employees [ADR-04]) |
| Logging | SLF4J/Logback JSON. Correlation id per request (MDC). **Emails, names and tokens are never logged** (masking converter). Security events go to audit |
| Configuration | `application.yml` + profiles `dev`, `demo`, `test`. Secrets (DB password, JWT key, Anthropic key) from env vars only |
| Performance | Indexes listed in §5.3; server-side pagination; pre-computed calc runs; ~1.2 k employees — no caching layer needed |
| Testability | Pure calculators + golden-file tests; Testcontainers PostgreSQL for integration |
| Determinism | Explicit ordering in every query feeding outputs; `BigDecimal` for rates/hours with full precision; rounding only in presentation |
| Time zones | Dates are `LocalDate`. LinkedIn timestamps keep the original label (PST/PDT) and are parsed with a fixed `America/Los_Angeles` zone for ordering; their date part is used as the activity date [A-14] |

---

## 10. Project folder structure

```
klx-learning-hub/
├── documentation/                 # analysis deliverables (this phase) + source/ (datasets, FD)
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/pt/klx/learninghub/
│       │   ├── shared/   identity/   org/   catalogue/   assignment/   request/
│       │   ├── certification/   ingestion/   compliance/   kpi/   learningpath/
│       │   ├── access/   ifcam/   notification/   config/   audit/   ai/   dashboard/   admin/
│       │   └── LearningHubApplication.java
│       ├── main/resources/  application*.yml  db/migration/  ai/prompts/
│       └── test/java/…      # unit (rules), integration (Testcontainers), security, golden files
├── frontend/
│   └── src/app/  core/  shared/  features/{login,me,team,training,finance,kpis,assistant,notifications}/
├── data/                          # mounted read-only input datasets (copied from documentation/source)
├── outputs/                       # baseline IFCAM CSV, Change Report, diagnostics, test report
├── docker-compose.yml             # postgres (+ app) for reproducible run
└── README.md                      # run instructions (AT16)
```

---

## 11. Technology justification

| Choice | Why | Alternatives rejected |
|---|---|---|
| Java 21 + Spring Boot 3.x | Team strength; Spring Security mature for RBAC/method security; records for DTOs | Node/NestJS (team less fluent) |
| Spring Data JPA/Hibernate + **native SQL for KPI aggregation** | JPA for CRUD; set-based SQL or in-memory streams for calculations keep them exact and fast | Pure JPA for analytics (N+1, slow) |
| PostgreSQL 16 | Constraints, partial unique indexes, JSONB for raw rows, `pg_dump` snapshots, trigram search | H2 (behaviour drift vs prod; but allowed as fallback for unit tests) |
| Flyway | Reproducible clean environment (AT16) | `ddl-auto=update` (non-deterministic) |
| Apache Commons CSV + Apache POI (streaming for KLx360) | Robust BOM/delimiter/quoting; native XLSX types | Hand-written parsers |
| JJWT (or Spring OAuth2 Resource Server with HMAC) | Stateless short-lived tokens, simple | Server sessions + CSRF (also acceptable, see ADR-03) |
| springdoc-openapi | API contract for the tester | — |
| Angular + Reactive Forms | Team strength; typed forms; guards/interceptors | — |
| Anthropic Java SDK / plain HTTP client to Claude API (`claude-sonnet-5-5` default, configurable) | Strong instruction following and tool use; the provider interface allows a swap | Calling the LLM from the browser (would leak keys and data) |
| Testcontainers, JUnit 5, Mockito, REST Assured; Angular TestBed; Playwright (smoke E2E, optional) | Real DB behaviour; API-level security tests | — |
| Docker Compose | One-command run for the jury | Kubernetes (pointless for 24 h) |
