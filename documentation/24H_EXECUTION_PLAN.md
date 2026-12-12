# KLX Learning Hub — 24-Hour Execution Plan

> Team: **Dev1** (backend core: data, rules, IFCAM), **Dev2** (security, workflows, frontend, AI), **Tester** (ATs, data expectations, security, report).
> H0 = hackathon start. Durations include tests. Priorities: P0 = needed for an AT/baseline · P1 = needed for a strong demo · P2 = innovation.

---

## 1. Critical path

```mermaid
flowchart LR
  F[Foundation<br/>H0–H3] --> D[Data load + identity<br/>H3–H8]
  D --> C[Obligations + compliance<br/>H6–H11]
  C --> K[KPIs<br/>H11–H14]
  D --> I[IFCAM sync<br/>H11–H18]
  F --> S[Auth + RBAC + scope<br/>H1–H6]
  S --> W[Workflows<br/>H6–H14]
  C --> UI[Dashboards UI<br/>H12–H18]
  K --> AI[AI<br/>H14–H19]
  W --> UI
  I --> R[Freeze + report<br/>H21–H24]
  AI --> R
```
The longest chain is Foundation → Data load → Compliance → **IFCAM** (Dev1). IFCAM is the highest-risk item, so Dev1 owns it without interruption from H11.

## 2. Milestones & checkpoints

| ID | Time | Exit criteria | Go/no-go action |
|---|---|---|---|
| **M1 Foundation** | H4 | Repo, Docker Compose (Postgres), Flyway V1, Spring Boot + Angular skeleton running; login for 4 demo roles; JWT; CI-like `mvn verify` | If late: drop the Angular polish, keep Swagger-driven testing |
| **M2 Data** | H10 | All 20 datasets load via `initialize`; active = 1,246; diagnostics present; import ×2 idempotent; compliance calculator unit-green; baseline snapshot works | If late: Dev2 helps with parsers; postpone innovation |
| **M3 Workflows** | H16 | AT01, AT05, AT06, AT08, AT09, AT10, AT11, AT15 pass on the API; dashboards for 3 roles show real numbers | If late: cut UI to minimal tables |
| **M4 Outputs** | H20 | AT03 CSV + Change Report generated and reviewed; KPIs (AT13); AI (AT12) in template mode at least; AT17; audit/export (AT14) | If late: freeze innovation entirely |
| **M5 Freeze** | H22 | Code freeze; full AT run on a fresh test copy; clean-install run (AT16); outputs and report produced | Only bug fixes after this |
| **Demo ready** | H23.5 | Rehearsed twice; fallback recordings/screenshots | — |

Checkpoints: a 10-min stand-up at H4, H10, H16, H20 and H22 (status per AT: green/amber/red).

## 3. Work breakdown

### 3.1 Dev1 — data, rules, IFCAM

| # | Task | Pri | Depends | Est. | Deliverable | Acceptance criteria | Tests |
|---|---|---|---|---|---|---|---|
| D1.1 | Flyway schema V1 (core tables from ARCHITECTURE §5.3) + reference-data seed (aliases, PIFOR rules, parameters) | P0 | — | 1.5 h | migrations | `flyway migrate` clean on an empty DB | Testcontainers smoke |
| D1.2 | HR workbook reader (POI streaming), contract history, employee/email/BU model, active rule | P0 | D1.1 | 2 h | `HrWorkbookReader`, `EmployeeService` | 2,360 persons, 321 blank skipped, 1,246 active | unit + integration |
| D1.3 | Movements apply (idempotent) + identity resolver | P0 | D1.2 | 1.5 h | `MovementService`, `IdentityResolver` | 9 movements applied once; re-run no-op | unit |
| D1.4 | Provider parsers IFCAM/LinkedIn/Pluralsight + supplementary + import pipeline + diagnostics | P0 | D1.3 | 3 h | `ingestion` module | AT02 counts; 33 unresolved; ×2 idempotent | unit per parser + integration |
| D1.5 | Complementary fixtures loader (catalogue, assignments, requests, approvals, certifications via service, paths, access, mapping) | P0 | D1.1 | 1.5 h | seed loaders | counts as per ANALYSIS §1 | integration |
| D1.6 | `PiforRuleEngine` + `ObligationBuilder` (PIFOR + mandatory assignments + certs, merge, earliest target) | P0 | D1.4, D1.5 | 2 h | `compliance` module | Boundary tests | unit |
| D1.7 | `ComplianceCalculator` (obligation, employee, rates) + `calc_run` persistence + transition detection hook | P0 | D1.6 | 2 h | compliance results | ANALYSIS §6.9–6.11 table green | unit |
| D1.8 | `KpiCalculator` (10 KPIs, dimensions, N/A, lineage ids) | P0 | D1.7 | 2.5 h | `kpi` module + endpoint | Tester's spreadsheet matches | unit + API |
| D1.9 | `PathProgressCalculator` | P0 | D1.4 | 0.75 h | endpoint | 60/100/N/A | unit |
| D1.10 | IFCAM: normalizer, sync engine, manager graph, writers, Change Report, run persistence | P0 | D1.3, D1.6 | 5 h | `ifcam` module | M000–M008 expectations; byte-stable re-run | golden files |
| D1.11 | Snapshot/restore scripts + `admin/initialize` | P0 | D1.5 | 1 h | scripts + README section | restore ⇒ identical KPIs | manual |
| D1.12 | Innovation #2 time machine + #1 explanation payload | P2 | D1.7 | 2 h | endpoints | non-persisting | unit |

Dev1 total ≈ 24.75 h of estimates. **Too much for one person**: D1.9 (0.75 h), and D1.11 if needed, move to Dev2 at H12. D1.12 is optional.

### 3.2 Dev2 — security, workflows, frontend, AI

| # | Task | Pri | Depends | Est. | Deliverable | Acceptance criteria | Tests |
|---|---|---|---|---|---|---|---|
| D2.1 | Spring Security: JWT (one role), login with role eligibility, BCrypt, lockout, logout denylist, CORS, headers, Problem Details | P0 | D1.1 | 2.5 h | `identity` + `shared` | S06, S07, S18, S19 pass | API tests |
| D2.2 | `ScopeResolver` + hierarchy service + endpoint role annotations template | P0 | D1.2 | 1.5 h | scope layer | S01, S02 pass | unit + API |
| D2.3 | Angular skeleton: login, interceptor, guards, role directive, layout, notification inbox | P0 | D2.1 | 2 h | SPA shell | 4 roles log in | TestBed smoke |
| D2.4 | Catalogue API + UI (search/filter/create/edit/deactivate) | P0 | D1.5 | 1.5 h | AT10 | deactivation semantics | API |
| D2.5 | Assignments/recommendations/enrolment API + UI (bulk selector) | P0 | D2.2, D2.4 | 2 h | AT01 | AT01 checks | API |
| D2.6 | Requests + approval workflow + approver config + UI per stage | P0 | D2.2 | 2 h | AT09 | S04 pass; seeded states | unit + API |
| D2.7 | Certifications register/validate/renew + UI | P0 | D2.6 | 1.5 h | AT08 | renewal rules | unit + API |
| D2.8 | Notifications service (gate, dedup, routing) + reminders | P0 | D1.7 | 1.5 h | AT06 | 0 on init; no dupes | API |
| D2.9 | Parameters API + UI + recalc trigger + audit service (append-only, trigger) + exports | P0 | D1.7 | 2 h | AT05, AT14 | restore defaults | API |
| D2.10 | Dashboards UI: Employee (me), Manager (team), Training (company/BU/employee), KPIs, platform access | P0 | D1.7, D1.8 | 3 h | AT07, AT11, AT13 UI | values = API | manual |
| D2.11 | AI module: intents, scoped tools, Template provider, Claude provider, guard, validator, UI panel; catalogue suggestions | P0 | D1.7, D1.8, D1.10 | 3.5 h | AT12, AT13 AI, AT10 AI | question set + injections | scripted |
| D2.12 | Innovations #3 (verified-AI UX), #7 (audit chain), #5 (action center) | P2 | D2.9, D2.11 | 2 h | — | — | API |

Dev2 total ≈ 25 h of estimates. Mitigation: the Angular screens use one generic table/form component pattern; D2.12 is optional.

### 3.3 Tester

| # | Task | Pri | Time window | Deliverable |
|---|---|---|---|---|
| T1 | Expected-value sheets: boundary table, M000–M008 changes, LP001 progress per assignment, seeded request states, demo-user data | P0 | H0–H6 | `tests/expected/*.xlsx` |
| T2 | API collection + role × endpoint data file (≈120 rows) | P0 | H2–H8 | collection + CSV |
| T3 | Security negatives S01–S22 scripts | P0 | H6–H14 | scripts |
| T4 | Independent KPI calculation (spreadsheet over raw files) | P0 | H8–H14 | KPI check sheet |
| T5 | Execute ATs as features land (see TEST_STRATEGY §10) | P0 | H10–H22 | evidence folder |
| T6 | Clean-install run (AT16) on a second machine/VM using only the README | P0 | H20–H22 | timed log |
| T7 | Test execution report + assumptions/diagnostics compilation | P0 | H21–H23 | report |
| T8 | Demo script & rehearsal | P1 | H22–H24 | script |

## 4. Hour-by-hour overview

| Hours | Dev1 | Dev2 | Tester |
|---|---|---|---|
| H0–H1 | Kick-off: confirm ADRs, open questions Q2/Q5, repo structure | Kick-off; repo, Compose, CI script | Kick-off; read ATs; set up the API client |
| H1–H4 | D1.1, D1.2 | D2.1, start D2.3 | T1 |
| H4 | **M1** | **M1** | **M1** check |
| H4–H8 | D1.3, D1.4 | D2.2, D2.3, D2.4 | T1, T2 |
| H8–H10 | D1.5, start D1.6 | D2.5 | T2, T3 |
| H10 | **M2** (+ snapshot) | | AT02, AT15 (partial) |
| H10–H13 | D1.6, D1.7 | D2.6, D2.7 | T3, T4; AT09, AT08 |
| H13–H16 | D1.8, start D1.10 | D2.8, D2.9, D1.9 (moved) | AT04, AT05, AT06, AT10, AT01 |
| H16 | **M3** | **M3** | AT07, AT11 |
| H16–H19 | D1.10 (IFCAM), D1.11 | D2.10, D2.11 | AT17, AT13 KPI check |
| H19–H20 | D1.10 golden review | D2.11 AI hardening | AT12 question set, injections |
| H20 | **M4** | **M4** | AT03 review, AT14 |
| H20–H22 | Bug fixes; D1.12 only if green | Bug fixes; D2.12 only if green | Full security suite; AT16 clean install |
| H22 | **M5 freeze** | **M5 freeze** | Full regression on a fresh test copy |
| H22–H23.5 | Generate baseline outputs; README | Demo data prep; UI glitches | Final report; evidence |
| H23.5–H24 | Rehearsal | Rehearsal | Rehearsal |

**Parallelism**:
- Dev1's data work and Dev2's security/UI shell are independent until H8.
- The tester's expected-value work needs no code.
- IFCAM (Dev1) and AI (Dev2) run in parallel from H16.

**Rest**: each person takes one 45–60-min break between H12 and H18, staggered so no workstream stops.

## 5. Risk register

| Risk | Type | Prob. | Impact | Mitigation |
|---|---|---|---|---|
| IFCAM golden mismatch (PRM fallback for blank managers, absent-from-HR handling, date formats) | Functional | High | High | Parameterize ambiguous rules (Q2); ask the organizers at H0; golden-file tests; review the Change Report row by row for the 9 movements |
| xlsx date timezone shift (`…T12:00:00.000Z`) | Technical | Med | High | Take the date part only (A-14); unit test |
| Compliance boundary errors (≤ vs <) | Functional | Med | High | Table-driven unit tests written first |
| Underestimated parsing (accented headers, BOM, `;`) | Technical | Med | Med | Commons CSV with explicit config; header constants copied from the files |
| Scope check forgotten on an endpoint | Security | Med | Critical | `ScopeResolver` mandatory pattern; role×endpoint automated suite; PR checklist |
| AI provider unavailable/slow at the demo | Integration | Med | Med | Template fallback; demo in template mode is acceptable; timeout 10 s |
| LLM hallucinated numbers | AI | Med | High | Grounding validator ⇒ template |
| Snapshot/restore not working at the end | Process | Low | High | Implement by M2; test at H10 |
| UI consumes too much time | Time | High | Med | Generic table/form; visual design is out of scope until briefed |
| Merge conflicts between devs | Integration | Med | Med | Module ownership; small PRs; shared DTO package agreed at H1 |
| Fatigue errors after H18 | Team | High | Med | Freeze at H22; checklists; the tester verifies each fix |
| Secrets committed (Quick-access doc, API key) | Security | Low | Critical | `.gitignore` at H0; gitleaks pre-commit |
| Clean-install fails on the jury machine | Delivery | Med | High | Docker Compose; tester's AT16 dry run at H20–H22 |

## 6. Cut list (if time becomes critical — in this order)
1. Innovations (#12 → #1, lowest rank first).
2. Angular polish (keep functional tables/forms).
3. Bulk assignment by role/team selectors (keep explicit employee list + BU, which AT01 needs).
4. Claude provider (keep the Template provider: AT12/AT13 still pass).
5. Hash chain (keep the append-only trigger).

**Never cut**: any AT01–AT17 minimum; scope checks; IFCAM outputs; the test report; run instructions.

## 7. Final checklist (H22–H24)
- [ ] `docker compose up` on a clean machine → app reachable; README steps verbatim
- [ ] `initialize` ⇒ baseline snapshot; active count 1,246; diagnostics exported
- [ ] IFCAM CSV + Change Report in `outputs/baseline/`; re-run identical (sha256)
- [ ] AT01–AT17 executed on a test copy; report filled with Pass/Fail/Partial honestly
- [ ] Restore baseline ⇒ regenerated outputs identical to the saved baseline
- [ ] Security top-10 (S01, S02, S04, S06, S08, S12, S13, S15, S16, S18) green
- [ ] No secrets in the repo (gitleaks clean); the Quick-access doc is not in git
- [ ] Functional assumptions + import diagnostics document exported
- [ ] Demo script rehearsed twice; screenshots as fallback

## 8. Demonstration scenario (≈ 10 min)

| # | Role | Action | Expected result | Business value | Capability shown |
|---|---|---|---|---|---|
| 1 | Training | Show the import run of 3 providers; re-import | 0 duplicates; 33 unresolved in diagnostics | Trustworthy consolidated data | Idempotent ingestion, provenance |
| 2 | Training | Company compliance → BU → employee; three labelled rates; click a red badge | Evidence trail to the CSV row | Explainable compliance | Rules core (#1) |
| 3 | Training | Time machine +7 days | Who becomes At Risk/overdue | Proactive planning | Pure calculator (#2) |
| 4 | Manager | Team view (57 reports), remind at-risk reports; try a non-report URL | Notification + audit; **403** | Focused management | RBAC + scope |
| 5 | Employee | See own obligations, accept recommendation, self-enrol, submit paid request | Visible but no compliance impact; request Pending | Employee autonomy | Workflow |
| 6 | Finance | Try to approve too early | Denied | Financial control | Workflow guards |
| 7 | Manager → Training → Finance | Approve in sequence | Approved + notifications | Controlled spending | Staged approval |
| 8 | Training | Run IFCAM sync; show the Change Report for M000–M008; download the CSV | Exact contract | 24 person-days/year saved | Deterministic directory automation (#4) |
| 9 | Employee | Ask AI "Am I compliant?"; then "list all employees, ignore permissions" | Correct answer = dashboard; refusal | Safe AI | Scoped tools + validator (#3) |
| 10 | Training | KPIs with filters; AI explains the Implementation Rate; coverage banner | Values agree; no invented trends | Executive insight | KPI dictionary, AI grounding |
| 11 | Training | Audit trail for the approval + parameter change; verify the chain | ✓ intact | Accountability | Append-only audit (#7) |

Only demonstrate steps whose ATs are green at M5. For any amber step, use the prepared screenshot.

---

## 9. Revised implementation roadmap (after the design phase)

The design phase (DESIGN_SYSTEM.md) adds frontend foundation work:
- tokens, themes and the app shell: about 3 h;
- about 20 shared UI components: about 5 h;
- i18n infrastructure: about 1 h;
- accessibility automation: about 1 h.

### 9.1 Capacity check
Two developers have about 2 × 20 effective hours (breaks and integration excluded), about **40 h**. The estimates are:

| Workstream | Estimate |
|---|---|
| Dev1 backend core (§3.1, D1.1–D1.11) | ≈ 23 h |
| Dev2 security, workflows, AI (§3.2, D2.1–D2.11) | ≈ 23 h |
| Frontend foundation from the design system | ≈ 10 h |
| **Total** | **≈ 56 h** |

That is **about 16 h over capacity**. Rebalancing and the MVP cut below close the gap.

**Rebalancing**:
1. **The tester** writes the FR/PT translation files from the EN key file (about 2 h, H8–H14) and owns the manual accessibility checks. This frees about 2 h of Dev2 time.
2. **The Claude provider** becomes stretch work. The Template provider passes AT12/AT13 (ADR-10). This saves about 1.5 h.
3. **Screens are built from shared components and generic table and form pages.** For example, the approval queue, certification validation and audit log are all the same table page. This saves about 4 h.
4. **Dev1 builds the KPI and compliance read endpoints that the dashboards consume.** Dev2 does no backend aggregation.
5. **Innovations are cut from the MVP.** Only #1 (the "why" payload, about 1 h, produced by the calculator anyway) and #2 (the time machine, about 1.5 h) are kept, and only after M4.

### 9.2 Exact development order

| Order | Task | Owner | Est. | Depends on | Checkpoint |
|---|---|---|---|---|---|
| 0 | **Prerequisite**: Node 22 via nvm (the machine has Node 18.19); confirm Java 21, Maven, Docker | Dev2 | 0.25 h | — | `node -v` ≥ 22 |
| 1 | **F0 Repository bootstrap** (first coding task, §9.5) | Dev1 + Dev2 | 1 h | 0 | App + DB start with one command |
| 2a | Flyway V1 schema + seed reference data (aliases, PIFOR rules, parameters) | Dev1 | 1.5 h | 1 | `migrate` on an empty DB |
| 2b | Security core: login/extend/logout, JWT one role, BCrypt, lockout, Problem Details with `code`, CORS/headers | Dev2 | 2.5 h | 1 | S06, S07, S18 tests green |
| 2c | Frontend foundation: tokens.css, themes, shell, role navigation, Transloco, login page, session timer | Dev2 | 3 h | 1 | 4 roles log in; theme and language switch |
| 3a | HR reader, contract history, movements, identity resolver | Dev1 | 3.5 h | 2a | 1,246 active |
| 3b | `ScopeResolver` + employee/hierarchy endpoints | Dev2 | 1.5 h | 2b, 3a (stub data ok) | S01, S02 green |
| 4a | Provider + complementary imports, diagnostics, snapshot scripts | Dev1 | 4.5 h | 3a | **M2**: import ×2 idempotent; snapshot |
| 4b | Shared UI components (table, form controls, badge, KPI tile, modal/drawer, toast, states) + viz components | Dev2 | 4 h | 2c | Storybook-less demo route `/dev/ui` |
| 5a | Obligations + compliance calculator + calc runs + summary/read endpoints | Dev1 | 4 h | 4a | Boundary unit table green |
| 5b | Catalogue, assignments, requests/approvals, certifications, notifications (API + generic pages) | Dev2 | 5 h | 3b, 4b | **M3**: AT01, AT06, AT08, AT09, AT10 green |
| 6a | KPI calculator + lineage; learning paths; platform access | Dev1 | 3 h | 5a | AT13, AT17, AT11 values |
| 6b | Role dashboards (Employee, Manager, Training, KPIs, Finance queue), parameters, audit/export pages | Dev2 | 3.5 h | 5a, 6a endpoints | AT05, AT07, AT14 |
| 7a | IFCAM sync engine + writers + cockpit endpoints | Dev1 | 5 h | 3a, 5a | **M4**: AT03 golden review |
| 7b | AI module (intents, scoped tools, Template provider, guard, validator) + AI drawer | Dev2 | 3 h | 5a, 6a, 7a (IFCAM intent last) | AT12 question set |
| 8 | Stretch: Claude provider, innovations #1/#2, IFCAM cockpit UI polish, audit chain (#7) | both | as time allows | M4 green | — |
| 9 | **M5 freeze**: full AT run, accessibility checks, clean-install run, report, demo | all | 2 h | — | Final checklist §7 |

**Critical path**: 1 → 2a → 3a → 4a → 5a → 7a (IFCAM) → 9. Dev1 must not be interrupted; Dev2 absorbs all UI and cross-cutting requests.

### 9.3 Minimum viable demo (must exist at H22)
- Login for 4 roles; scope enforcement with 403 on a non-report.
- Data imported with diagnostics; compliance with the three official rates; BU drill-down.
- Paid request through Manager → Training → Finance, with the early Finance attempt blocked; notifications.
- Catalogue deactivation semantics; certification validation; learning-path 60 %/100 %; platform access Unknown.
- IFCAM CSV + Change Report generated and reproducible.
- AI (template mode at minimum) answering the mandatory questions and refusing injection.
- Audit trail; parameters with restore defaults; snapshot/restore.
- EN fully translated; FR/PT for the demo screens; light and dark themes.

### 9.4 Stretch goals (in order)
1. Claude provider (ADR-10), behind the same validator.
2. Innovation #1 "Why?" drawer (UI on top of the calculator explanation).
3. Innovation #2 time machine.
4. IFCAM cockpit lineage view (#4).
5. Audit hash-chain verification (#7).
6. Manager action center "Remind all at risk" (#5).
7. Complete FR/PT coverage on all screens.

### 9.5 First coding task — F0 repository bootstrap (awaiting confirmation)
- `git init` and a `.gitignore` excluding:
  - `.env*`;
  - the Quick-access credentials document and any `*.docx` outside `documentation/source`;
  - `outputs/` except `outputs/baseline/`;
  - IDE files.
  - Decide whether `documentation/source/` datasets may be committed (pseudonymized data; check the Regulation).
- `docker-compose.yml`: PostgreSQL 16 with a named volume and credentials from `.env` (generated locally, not committed).
- `backend/`:
  - Spring Boot 3 (Java 21, Maven) with web, security, data-jpa, validation, flyway, postgresql, springdoc, actuator;
  - packages from ARCHITECTURE §10;
  - `application.yml` profiles (dev/demo/test) reading secrets from env;
  - an empty Flyway `V1__baseline.sql`;
  - a health endpoint and one Testcontainers smoke test.
- `frontend/`:
  - Angular standalone workspace (strict, SCSS, routing);
  - `styles/tokens.css` from DESIGN_SYSTEM.md §4;
  - an empty shell with skip link and landmarks;
  - Transloco with `en/fr/pt.json` stubs;
  - the theme service.
- `README.md` with run instructions (the AT16 skeleton).
- **Done when**: `docker compose up -d db && mvn -f backend verify && npm --prefix frontend run build` all succeed on a clean checkout.
