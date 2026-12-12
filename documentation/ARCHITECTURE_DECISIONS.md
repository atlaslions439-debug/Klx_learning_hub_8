# KLX Learning Hub — Architecture Decision Records

Format per ADR: Context · Options · Decision · Justification · Consequences · Trade-offs. Status: all **Proposed** (to be confirmed at the kick-off).

---

## ADR-01 Modular monolith
- **Context**: 24 h, 2 developers, 17 mandatory areas sharing one rules core and one population.
- **Options**: (a) microservices; (b) modular monolith; (c) a single unstructured app.
- **Decision**: (b) One Spring Boot app, one PostgreSQL. Package-per-module with public service interfaces.
- **Justification**: There is no independent scaling need, and transactions span modules (an approval creates an assignment). Fastest to build, test and run.
- **Consequences**: Module boundaries are enforced by convention (and optionally an ArchUnit test). One deployable.
- **Trade-offs**: Less "enterprise theatre". It can be explained to the jury as the deliberate choice it is.

## ADR-02 Pure deterministic rules core
- **Context**: Outputs are compared exactly with private golden files, and dashboards, exports and AI must agree.
- **Options**: (a) rules in SQL views; (b) rules spread across services; (c) pure Java calculators fed by snapshots.
- **Decision**: (c) `ComplianceCalculator`, `KpiCalculator`, `PathProgressCalculator`, `PiforRuleEngine` and `DirectorySyncEngine` are pure, with no clock and no I/O. Results are persisted per `calc_run`.
- **Justification**: Exhaustive unit tests on boundaries; one source of truth; reproducible baselines.
- **Consequences**: Data volume is small enough for in-memory calculation (< 1 s).
- **Trade-offs**: Results are slightly stale between recalculations. Mitigated by recalculating synchronously after every mutating command.

## ADR-03 Authentication: demo person + single selected role, JWT
- **Context**: FD §3.9: "demo sessions, not credentials"; each session has exactly one role; Training and Finance are the same person in separate sessions. The security evaluation still expects real authentication.
- **Options**: (a) no auth, role dropdown; (b) server session cookies; (c) short-lived JWT with one `role` claim; (d) external IdP (Keycloak).
- **Decision**: (c) `POST /auth/login {email, role, password}`. The server verifies the password (BCrypt; demo passwords are generated at seed time and written to the local `.env`/README, not committed) **and** that the person is eligible for that role. The JWT has HS256, a 15-min TTL, `sub`, `role` (exactly one), `jti` and `sid`. Logout puts the `jti` on a denylist. No refresh token: re-login (demo).
- **Justification**: Stateless, simple. "One role per token" makes "never combine permissions" true by construction.
- **Consequences**: The token lives in memory in the SPA (not localStorage) to reduce XSS exposure. A page reload ⇒ re-login (acceptable), or use an httpOnly SameSite=Strict cookie + CSRF token as a variant.
- **Trade-offs**: (b) would avoid token handling but needs CSRF. (d) costs hours of setup.
- **Amendment (design phase, WCAG 2.2.1 Timing Adjustable)**: A 15-min session with no extension would fail 2.2.1. Add `POST /auth/extend`: a valid, non-revoked token is exchanged for a new 15-min token with the same `sub`/`role` and a new `jti`; the old `jti` is revoked. The endpoint is rate-limited and audited, with an absolute session cap of 8 h. The SPA shows an expiry warning 2 min before `exp` with an "Extend session" action.

## ADR-04 Authorization in three places: endpoint role, service scope, query scope
- **Context**: IDOR and non-report access are explicit ATs (AT07, AT15). The frontend is not a security boundary.
- **Options**: (a) controller annotations only; (b) Postgres row-level security; (c) role annotation + `ScopeResolver` in services + scope-parameterized repositories.
- **Decision**: (c). The `ScopeResolver` computes the allowed employee-id set from the token: self, direct reports, all, or none. Every read/write that targets an employee calls `assertCanView/assertCanAct`. List queries take a `Scope`. Out-of-scope single-resource access ⇒ **403** with a generic body (a 404 would also hide existence; we choose 403 because the AT says "deny").
- **Justification**: Defense in depth that is easy to test. RLS is powerful but slow to set up and debug in 24 h.
- **Consequences**: A mandatory code-review checklist item: "every repository call with an employee id goes through scope".
- **Trade-offs**: RLS is listed as a future hardening step.

## ADR-05 Parameters as versioned data, reference date as a parameter
- **Context**: AT05 (persist, recalc, restore defaults, audit) and AT04 (advance the reference date on a test copy).
- **Decision**: A `parameter` table with typed values and a version; `parameter_history`; defaults in a migration seed; a `ReferenceDateProvider` replaces `LocalDate.now()`. The approval sequence and output schemas are **not** parameters.
- **Consequences**: All calculations take `Parameters` explicitly. Changing a parameter triggers a recalculation and audit.
- **Trade-offs**: None significant.

## ADR-06 Snapshot / restore by PostgreSQL template databases
- **Context**: FD §4.1 mandates initialize → snapshot → isolated test → restore → compare.
- **Options**: (a) re-import everything each time; (b) `pg_dump`/`pg_restore`; (c) `CREATE DATABASE test TEMPLATE baseline`; (d) application-level export.
- **Decision**: (c) for test copies (seconds), with (b) as the portable artifact delivered with the solution. The app's datasource is selected by profile/env (`baseline` vs `test`).
- **Justification**: Exact, fast, and needs no code in the domain.
- **Consequences**: The run instructions document the 3-step protocol. The tester works only on the `test` DB.
- **Trade-offs**: Requires DB superuser rights in the local Docker environment (acceptable). The production DB user remains least-privileged.

## ADR-07 Idempotent imports via content hash + natural keys
- **Context**: AT02: re-importing must not duplicate, but genuine repeated attempts must be retained.
- **Decision**: Each source row is stored with `(provider, sha256(normalized raw row))`, UNIQUE. Complementary fixtures use their natural ids (CourseID, RequestID, MovementID…), UNIQUE. Movements use MovementID.
- **Justification**: Two distinct attempts differ in at least one field (session, dates), so both are kept. The identical row re-imported is skipped.
- **Consequences**: If a provider re-exports the same activity with an updated progress value, that is a *new* row. Acceptable for the PoC and documented.
- **Trade-offs**: A provider-specific business key would be more semantic but riskier to get wrong.

## ADR-08 Request state derived from the decision log
- **Context**: Seeded requests have a stored state *and* decisions. AT09 requires consistency. [Data] Derivation reproduces all 100 states.
- **Decision**: The state is computed by `ApprovalWorkflow.derive(decisions, isPaid)`. On seed, compare it with the file's `State` and emit a diagnostic on mismatch.
- **Consequences**: Illegal states are impossible. UQ(request_id, sequence) + a row lock prevent races.

## ADR-09 AI as a constrained tool-calling layer over authorized services
- **Context**: AT12/AT13: values must match the dashboards; permissions must hold under prompt and source-data injection.
- **Options**: (a) RAG over a DB dump; (b) text-to-SQL; (c) intent → scoped tools → LLM phrasing → validation.
- **Decision**: (c).
  1. The `IntentRouter` maps the question to an allow-listed intent per role (mandatory questions from FD §2.12 + catalogue suggestion + KPI explanation).
  2. Each intent has a **tool** that calls the normal services with the caller's `Scope`.
  3. Tool output is structured JSON wrapped as untrusted data.
  4. The LLM only phrases and explains.
  5. The `GroundingValidator` checks that every number, date, status and person name in the answer appears in the facts.
  6. On failure, or with no LLM, the `TemplateProvider` renders a deterministic answer.
- **Justification**: Text-to-SQL and broad RAG cannot guarantee scope or exact numbers.
- **Consequences**: Unsupported questions get an honest "I can answer questions about…" reply. Missing data ⇒ "unavailable".
- **Trade-offs**: Less open-ended conversation. Fine for a grounded enterprise assistant.

## ADR-10 Claude API with deterministic fallback
- **Context**: The team chose the Claude API. There may be no network or key on demo day.
- **Decision**: `AiProvider` interface with `ClaudeProvider` (model configurable, default `claude-sonnet-5-5`, temperature 0, max tokens bounded, 10-s timeout) and `TemplateProvider`. Provider selection is by env var; on timeout or error, fall back automatically. The API key comes from env only.
- **Consequences**: AT12/AT13 pass in both modes. Only minimized, scoped facts are sent to the external API (no DOB, gender, nationality; emails replaced by display names or ids where possible).
- **Trade-offs**: An external data transfer of pseudonymized data. Documented in SECURITY_ANALYSIS §6 and must be acceptable under the Regulation (open question).

## ADR-11 Append-only audit with optional hash chain
- **Context**: AT14 and the security evaluation: audit records must be tamper-resistant.
- **Decision**: An `audit_event` table. A DB trigger rejects UPDATE/DELETE. The app DB role has INSERT/SELECT only. Each row stores `hash = sha256(prev_hash || canonical(row))` (the verification endpoint is an innovation item).
- **Consequences**: Snapshot restore replaces the whole DB (allowed by FD §4.1: discard the test copy) rather than deleting events.

## ADR-12 In-app notifications with dedup keys and an initialization gate
- **Context**: AT06: no retrospective notifications; no duplicates on reprocessing.
- **Decision**: A `system_state.INITIALIZED` gate. The dedup key is `type|subject|transition|recipient|eventId`, UNIQUE. Status transitions come from comparing consecutive calc runs.
- **Consequences**: Re-running the same calculation produces no new rows.

## ADR-13 File parsing libraries and input contracts
- **Decision**: Apache Commons CSV (explicit delimiter per source, BOM handling), Apache POI (streaming reader for the 2.6 k-row KLx360). Expected header sets are declared per source. Unknown or missing headers ⇒ the file is rejected.
- **Justification**: Hand parsing of quoted CSV with `;` and accented headers is error-prone.

## ADR-14 Flyway migrations, no `ddl-auto`
- **Decision**: The schema is defined in versioned SQL; Hibernate `validate` only.
- **Justification**: Clean-environment reproducibility (AT16); constraints such as partial unique indexes and CHECKs are explicit.

## ADR-15 IFCAM output generated from a canonical in-memory model
- **Context**: AT03 needs exact bytes: BOM, delimiter, CRLF, dates, header suffixes `#`/`!`.
- **Decision**: A `CanonicalDirectoryRow` record with the 28 fields in the exact order. One `IfcamCsvWriter` (`;`, CRLF, BOM, minimal quoting) and one `ChangeReportWriter` (`,`, CRLF, BOM). The JSON for Added/Removed is a canonical, key-ordered serialization.
- **Consequences**: Golden-file tests on the writers; easy diffing against expected files if they are ever provided.

## ADR-16 Angular SPA without a state library
- **Decision**: Standalone components, signals/RxJS services, no NgRx.
- **Justification**: Time. The screens are mostly server-driven tables and forms.

## ADR-17 Angular CDK + custom design tokens; no Material theme, no chart library
- **Context**: The product must look distinctly KLX, meet WCAG 2.2 AA, and be built in 24 h (DESIGN_SYSTEM.md).
- **Options**: (a) Angular Material; (b) a third-party UI kit; (c) Angular CDK behaviours + our own components styled by CSS tokens; charts via a library or (d) small hand-written SVG components.
- **Decision**: (c) + (d).
- **Justification**: The CDK provides tested accessibility behaviour (focus trap, live announcer, overlay, listbox, table) without a generic look. The required charts (stacked status bar, sorted bars, progress) are simple; custom SVG keeps full control of accessibility (caption + table view) and adds no dependency.
- **Consequences**: About 20 shared UI components to build (patterns in DESIGN_SYSTEM.md §5). Visual consistency comes from `tokens.css`.
- **Trade-offs**: More initial UI work than Material. Mitigated by building the components once in hour 1–6 and reusing them everywhere.

## ADR-18 Runtime i18n with Transloco (FR / EN / PT)
- **Context**: [User req] Immediate, persistent language switching in French, English and Portuguese.
- **Options**: (a) `@angular/localize` (compile-time, one build per locale); (b) ngx-translate; (c) Transloco; (d) a custom service.
- **Decision**: (c) Transloco with lazy JSON files, the MessageFormat plugin for plurals, and Angular locale data for dates/numbers.
- **Justification**: Runtime switching with no reload, actively maintained, small. (a) cannot switch instantly.
- **Consequences**: The backend stays language-neutral: errors carry a stable `code`; exports and API values are canonical. AI answers take a `language` parameter. Translation files are plain text (no HTML).
- **Trade-offs**: Untranslated keys are possible. A CI check compares the key sets of the 3 files.
