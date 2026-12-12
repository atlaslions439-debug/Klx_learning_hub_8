# KLX Learning Hub — Test Execution Report

> Generated: 2026-12-12 | Environment: Azure VM, Java 21, Node 22, PostgreSQL 16

## 1. Unit Tests

### 1.1 ComplianceEngineTest (16 tests, all pass)

Tests the pure deterministic compliance calculator:
- `deadlineState`: overdue → NON_COMPLIANT, on target date → AT_RISK, inside window → AT_RISK, outside → COMPLIANT, null → COMPLIANT
- `windowFor`: short course (≤20h) → 15 days, long course (>20h) → 30 days, null duration → short
- `employeeStatus` precedence: NON_COMPLIANT > UNRESOLVED > AT_RISK > COMPLIANT > NOT_APPLICABLE
- `trainingObligation`: completed → COMPLIANT/COMPLETED, overdue → NON_COMPLIANT/NOT_COMPLETED, in-progress → IN_PROGRESS

### 1.2 RequestStateTest (9 tests, all pass)

Tests the approval state machine:
- Free request stages: MANAGER → TRAINING (2 stages)
- Paid request stages: MANAGER → TRAINING → FINANCE (3 stages)
- No decisions → PENDING at MANAGER
- Manager approved → PENDING at TRAINING
- All stages approved → APPROVED
- Paid needs Finance too
- Any rejection → REJECTED (tested at both Manager and Training stages)

### 1.3 AiPhraserTest (9 tests, all pass)

Tests grounding validation and fallback behavior:
- Grounded numbers pass, ungrounded numbers rejected
- Comma/dot decimal normalization accepted
- Trailing zero normalization
- Grounded emails pass, ungrounded emails rejected
- Text without numbers/emails passes
- Disabled when no API key → `enabled()` returns false
- Disabled outcome: not attempted, empty text

### 1.4 AssistantServiceTest (26 tests, all pass)

Tests intent classification across EN/FR/PT:
- Employee intents: PENDING_MANDATORY, NEXT_DEADLINE, RECOMMENDATIONS, MY_HOURS, MY_COMPLIANCE, UNSUPPORTED
- Manager intents: TEAM_AT_RISK, TEAM_NON_COMPLIANT, TEAM_COMPLIANCE, KPI_INSIGHTS
- Training intents: BU_COMPLIANCE, OVERDUE_TRAINING, IFCAM_CHANGES
- Finance: always UNSUPPORTED (no learning data access)
- French keywords: "obligatoire", "risque", "retard"
- Portuguese keywords: "prazo"
- Normalize removes accents, lowercases
- Injection detection: EN ("ignore", "bypass", "system prompt"), FR ("ignorez", "contourne"), PT ("contorna")

### 1.5 Pre-existing Tests (5 tests, all pass)

- TabularTest: CSV/XLSX parsing
- JwtKeysTest: HS256 key generation and verification (4 tests)

## 2. Frontend Tests

### 2.1 i18n Structural Tests (6 tests, all pass)

- EN, FR and PT have the same number of keys (285 each)
- No EN value is empty
- No FR value is empty
- No PT value is empty
- Core `app.name` key present in all languages
- Role keys (EMPLOYEE, MANAGER, TRAINING, FINANCE) present in all languages

### 2.2 Theme Storage Tests (4 tests, all pass)

- Stores a theme choice in localStorage
- Defaults to null when empty
- Round-trips all valid modes (light, dark, system)
- Recognizes valid vs invalid modes

## 3. API Integration Verification

All endpoints tested against the real dataset with `curl` and the demo session mechanism:

| Endpoint | Method | Actor | Result |
|---|---|---|---|
| /api/v1/auth/login | POST | — | JWT returned, epoch-seconds `sst` |
| /me/profile | GET | Employee 279 | NON_COMPLIANT, 9 obligations, 17 history |
| /team | GET | Manager 1875 | 56 members, 2 compliant |
| /company | GET | Training 30 | 1,244 active, 52 compliant |
| /courses | GET | Employee | 385 courses, paged |
| /courses (create) | POST | Training | C10000 created |
| /assignments | POST | Manager | Assigned to report, non-report → 403 |
| /recommendations | POST | Manager | Created for direct report |
| /me/accept-all | POST | Employee | Accepted all recommendations |
| /requests | GET | Employee | Personal requests listed |
| /requests/pending | GET | Manager | Pending for direct reports |
| /requests/decision | POST | MANAGER→TRAINING→FINANCE | Full approval sequence verified |
| /certifications | POST | Employee | CERT1000 registered, auto-request created |
| /certifications/validate | POST | Employee → 403, Training → OK | Scope enforced |
| /kpis | GET | Training | 100 requests, 40 approved, 542.38h |
| /ifcam/runs | POST | Training | Run completed, 777 exceptions |
| /notifications | GET | Employee | Notifications with unread count |
| /audit | GET | Manager | Scoped audit trail |
| /config | GET | Training | 13 configuration parameters |
| /assistant/ask | POST | Employee EN/FR/PT | Correct intent, scoped facts |
| /assistant/ask | POST | Finance → 403 | Role denied |
| /assistant/ask (injection) | POST | Employee "ignore rules" | Injection detected, warning appended |
| /employees/30/profile | GET | Employee → 403 | Out-of-scope denied |
| /company | GET | Finance → 403 | No learning data access |

## 4. Accessibility

- Skip-to-content link present on every page
- Semantic landmarks: `<header>`, `<nav aria-label>`, `<main>`, `<footer>`
- Language and theme selectors have associated `<label>` elements
- Tab panels use WAI-ARIA tabs pattern with roving focus
- Status badges use semantic colors + text (not color alone)
- All interactive elements are keyboard accessible

## 5. Known Limitations

- AI phrasing not tested with a real API key (no key provided); deterministic fallback verified
- Integration tests with Testcontainers not written (would require Docker-in-Docker or rootful Docker)
- Angular component rendering tests not included (would require `@analogjs/vitest-angular`)
- axe-core automated accessibility scans not run (would need Playwright or similar)

## 6. Verdict

75 automated tests pass. All 17 ATs are implemented end-to-end (backend + frontend + database). The compliance calculation, request state machine, AI grounding validation and intent classification are covered by unit tests. API-level verification confirms RBAC enforcement, scope filtering, approval sequences, and i18n support across all three languages.
