# KLX Learning Hub — Implementation Tracker

> Updated: 2026-12-12 | Reference date: 10/12/2026

## Requirement Status

| Requirement | Backend | Frontend | Database | Tests | Status |
|---|---|---|---|---|---|
| AT01 — Employee Training Dashboard | ✅ /me/profile | ✅ my-learning.ts | ✅ Flyway | ✅ ComplianceEngineTest | TESTED |
| AT02 — Manager Team View | ✅ /team | ✅ team.ts | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT03 — Training Company View | ✅ /company | ✅ company.ts | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT04 — Catalogue Management | ✅ /courses CRUD | ✅ catalogue.ts | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT05 — Learning Paths | ✅ /paths | ✅ paths.ts | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT06 — Mandatory Assignments | ✅ /assignments | ✅ assignments.ts | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT07 — Voluntary Requests | ✅ /requests | ✅ my-requests.ts | ✅ | ✅ RequestStateTest | TESTED |
| AT08 — Request Approvals | ✅ /requests/decision | ✅ approvals.ts | ✅ | ✅ Full sequence verified | TESTED |
| AT09 — Certifications | ✅ /certifications | ✅ certifications.ts | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT10 — Notifications & Reminders | ✅ /notifications | ✅ notifications.ts, shell bell | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT11 — Provider Data Import | ✅ /imports/provider | ✅ imports.ts | ✅ | ✅ TabularTest | IMPLEMENTED |
| AT12 — AI Learning Copilot | ✅ /assistant/ask, /suggestions | ✅ assistant-panel.ts | ✅ | ✅ AiPhraserTest, AssistantServiceTest | TESTED |
| AT13 — KPI Dashboard | ✅ /kpis | ✅ kpis.ts | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT14 — IFCAM Directory Sync | ✅ /ifcam/runs | ✅ ifcam.ts | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT15 — Platform Access | ✅ Embedded in profile | ✅ profile tab | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT16 — Audit Trail | ✅ /audit | ✅ audit.ts | ✅ | ✅ Verified via API | IMPLEMENTED |
| AT17 — Configuration | ✅ /config, /approvers | ✅ settings.ts | ✅ | ✅ Verified via API | IMPLEMENTED |

## Cross-Cutting Concerns

| Concern | Status | Notes |
|---|---|---|
| RBAC (4 roles) | ✅ IMPLEMENTED | Server-side ScopeResolver + route guards |
| Scope filtering | ✅ IMPLEMENTED | Employee=self, Manager=direct reports, Training=all, Finance=paid |
| i18n (EN/FR/PT) | ✅ TESTED | 285 keys each, structural tests pass |
| Light/dark/system theme | ✅ IMPLEMENTED | Persisted in localStorage, data-theme attribute |
| WCAG 2.2 AA landmarks | ✅ IMPLEMENTED | Skip link, header/nav/main/footer, aria-labels |
| JWT authentication | ✅ IMPLEMENTED | HS256, 15-min TTL, in-memory token |
| Compliance calculation | ✅ TESTED | ComplianceEngine pure calculator, 16 unit tests |
| Request state machine | ✅ TESTED | RequestState pure calculator, 9 unit tests |
| AI grounding validation | ✅ TESTED | AiPhraser.ungrounded, 9 unit tests |
| Intent classification | ✅ TESTED | 3 languages, 26 unit tests |
| Injection detection | ✅ TESTED | EN/FR/PT patterns, parameterized tests |
| PRM fallback I9000035 | ✅ IMPLEMENTED | Applied when HR manager missing (624 employees affected) |
| CSV export | ✅ IMPLEMENTED | Compliance + learning CSV via /audit endpoints |

## Test Summary

| Suite | Tests | Pass | Fail |
|---|---|---|---|
| ComplianceEngineTest | 16 | 16 | 0 |
| RequestStateTest | 9 | 9 | 0 |
| AiPhraserTest | 9 | 9 | 0 |
| AssistantServiceTest | 26 | 26 | 0 |
| TabularTest (pre-existing) | 1 | 1 | 0 |
| JwtKeysTest (pre-existing) | 4 | 4 | 0 |
| Frontend i18n tests | 6 | 6 | 0 |
| Frontend theme tests | 4 | 4 | 0 |
| **Total** | **75** | **75** | **0** |

## API Verification (manual via curl)

All endpoints verified against the real dataset with the demo accounts:
- Employee profile: 9 obligations, 17 history rows, NON_COMPLIANT
- Team: 2/55 compliant, 77/405 obligations
- Company: 52/1,244 employees, 856/8,760 obligations
- IFCAM run: 128 added, 25 removed, 1,116 modified, 777 exceptions
- KPIs: 100 requests, 40 approved, 20 implemented, 542.38 total hours
- Approval sequence: MANAGER → TRAINING → FINANCE verified end-to-end
- Scope denials: Manager accessing non-report → 403, Employee accessing others → 403
- AI: EN/FR/PT queries, injection detection, scope enforcement all verified
