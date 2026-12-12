# KLX Learning Hub — Innovation Proposals

> Rule: innovation never displaces a mandatory AT or a security control. Every proposal reuses the deterministic rules core and the `ScopeResolver`, so it inherits correctness and permissions.

---

## 1. Classification

| Class | Items |
|---|---|
| **MUST HAVE** (official) | AT01–AT17, including the AI assistant (AT12), AI executive insights (AT13), AI catalogue suggestions (AT10), audit, certifications, platform access |
| **HIGH IMPACT** | #1 Explainable compliance · #2 Compliance time machine · #3 Verified-AI answers with evidence · #4 IFCAM sync cockpit |
| **QUICK WINS** | #5 Manager action center (one-click bulk reminders) · #6 Data-quality & identity cockpit · #7 Tamper-evident audit chain |
| **NICE TO HAVE** | #8 Predictive risk horizon · #9 Smart learning-path nudges · #10 Natural-language KPI filter |
| **FUTURE VISION** | #11 Skills-gap mapping from LinkedIn/Pluralsight skills · #12 Budget forecasting & licence optimization · #13 Teams/email delivery and provider APIs |

---

## 2. Proposals

### #1 Explainable compliance ("Why am I At Risk?")
1. **Problem**: Statuses are opaque. Employees and managers can't see *which* rule made them At Risk.
2. **Users**: Employee, Manager, Training.
3. **Value**: Fewer support questions, trust in the numbers, and it shows the jury rule fidelity.
4. **Behaviour**: Each status badge opens a panel showing the obligation, its source (PIFOR code GRGDP1 → C00006, or assignment A0001), the target-date derivation (IFCAM End of registration vs entry + 30), the window (15/30), the completion evidence (provider, file, row) and the rule applied ("due in 5 days ≤ 15-day window ⇒ At Risk").
5. **Architecture**: The calculator already produces a structured `Explanation` (rule id, inputs) per result. Store it in `compliance_result.explanation jsonb`. The UI renders it; the AI reuses it.
6. **Data**: `obligation_source`, `learning_activity.source_row_id`.
7. **AI dependency**: None (deterministic). The AI can paraphrase it.
8. **Security**: Same scope as the status itself.
9. **Complexity**: Low-medium. **Time**: 2–3 h.
10. **Demo potential**: ★★★★★. Click a red badge and see the evidence trail down to the CSV row.

### #2 Compliance time machine (what-if reference date)
1. **Problem**: Training wants to know who *will* become At Risk or overdue next month.
2. **Users**: Training, Manager.
3. **Value**: Proactive planning. It also demonstrates AT04/AT05 mechanics.
4. **Behaviour**: A slider for the reference date (+7/+30/+60 days) runs a **non-persisted** what-if calculation: projected statuses, rate deltas and a list of people crossing a threshold. "Apply" stays a separate, audited parameter change.
5. **Architecture**: The pure `ComplianceCalculator` is called with an alternative ref date; nothing is persisted and no notifications are generated.
6. **Data**: Existing.
7. **AI**: Optional narration ("23 employees in CACIB cross into Non-Compliant on 16/12 because…").
8. **Security**: Read-only; scoped; Manager sees only their team.
9. **Complexity**: Low. **Time**: 1.5–2 h.
10. **Demo**: ★★★★★.

### #3 Verified-AI answers (grounded, cited, refusal-aware)
1. **Problem**: Juries distrust LLM numbers.
2. **Users**: All AI users.
3. **Value**: An AI you can audit.
4. **Behaviour**: Every answer shows (a) the AI explanation labelled as AI and (b) a "Verified figures" table rendered from tool facts with the calc-run id and ref date, plus a ✓ badge when the `GroundingValidator` passes. Refusals are explained ("You can only see your direct reports").
5. **Architecture**: Already in ADR-09; this is the UX + validator surfaced.
6. **Data**: Tool facts.
7. **AI**: Claude, with template fallback.
8. **Security**: Strengthens it, because leakage attempts are visibly refused and audited.
9. **Complexity**: Medium (part of the mandatory work). **Time**: +1 h on top of AT12.
10. **Demo**: ★★★★★, live injection attempt on stage.

### #4 IFCAM sync cockpit (diff visualizer)
1. **Problem**: 24 person-days/year of manual directory work; reviewers need to see what changes before uploading.
2. **Users**: Training.
3. **Value**: The core business ROI of the challenge.
4. **Behaviour**: A run summary (Added/Removed/Modified/Unchanged counts, exceptions by type), a per-person before/after diff with the field-level reason ("M004 BU Change, LCL→CACIB ⇒ structure + PIFOR"), lineage to the HR row and movement, and download buttons.
5. **Architecture**: Reads `ifcam_change`, `ifcam_exception`, and the reason codes emitted by the engine.
6. **Data**: Run tables.
7. **AI**: The Training question "what changed in IFCAM?" uses it.
8. **Security**: Training-only.
9. **Complexity**: Low-medium. **Time**: 2 h.
10. **Demo**: ★★★★☆.

### #5 Manager action center
1. **Problem**: Managers must act on risks quickly.
2. **Behaviour**: A prioritized list of direct reports (Non-Compliant first, then At Risk by days left), with "remind all at risk" (one notification per person, deduplicated, audited) and "assign" shortcuts.
3. **Architecture**: Existing services + `ReminderService` bulk.
4. **Security**: Scope = reports; the server re-checks every id.
5. **Complexity**: Low. **Time**: 1 h. **Demo**: ★★★★☆.

### #6 Data-quality & identity cockpit
1. **Problem**: Unmatched rows, missing hours, unknown BUs and fallback managers silently distort KPIs.
2. **Behaviour**: A dashboard of diagnostics (33 unresolved IFCAM rows, 1,769 rows missing minutes, 2 Unresolved BUs, manager exceptions), with drill-down to source rows, and a "coverage" banner on the KPI page (LinkedIn Sep 30–Oct 31; Pluralsight Oct; IFCAM to 18 Nov).
3. **Value**: Satisfies "make limitations visible" [FD §4.2] in a jury-friendly way.
4. **Complexity**: Low (data already exists). **Time**: 1.5 h. **Demo**: ★★★★☆.

### #7 Tamper-evident audit chain
1. **Problem**: Audit integrity claims are usually unverifiable.
2. **Behaviour**: Each audit row is hash-chained. `GET /audit/verify` recomputes the chain and shows "✓ 1,234 events intact". A demo shows that a manual DB edit breaks the chain at row N.
3. **Security**: Strong differentiator for the security evaluation.
4. **Complexity**: Low. **Time**: 1 h. **Demo**: ★★★★☆.

### #8 Predictive risk horizon
- A deterministic forecast: obligations whose target date falls within N days with no recent activity (last activity > X days) are flagged "likely to miss". No ML is needed; it is a transparent rule and is labelled as a forecast, not a fact.
- Time 2 h. Demo ★★★☆☆. Risk: could be confused with official statuses, so keep it visually separate.

### #9 Smart learning-path nudges
- For partial LP001 assignments, suggest the next mandatory module (by sequence) with its catalogue URL, plus a nudge notification.
- Time 1 h. Demo ★★★☆☆.

### #10 Natural-language KPI filter
- "Show CACIB external employees in October" is mapped to filter parameters (intent extraction only). The numbers still come from the KPI API.
- Time 2 h. Demo ★★★☆☆. Security: the parsed filters are validated against scope.

### #11–#13 Future vision
- **#11** Skills-gap mapping from LinkedIn/Pluralsight skills.
- **#12** Budget forecasting and licence-usage optimization: Active entitlement with no activity ⇒ reclaim candidate. Note: the FD treats advanced licence management as optional.
- **#13** Live provider APIs, Teams/email delivery and IFCAM upload: excluded from the PoC by the FD.

---

## 3. Ranking

Scores 1–5; Security risk and Time are inverted (5 = low risk / fast).

| # | Proposal | Business value | User impact | Innovation | Feasibility | Security risk (inv.) | Time (inv.) | Demo | **Total /35** |
|---|---|---|---|---|---|---|---|---|---|
| 1 | Explainable compliance | 5 | 5 | 4 | 4 | 5 | 4 | 5 | **32** |
| 2 | Time machine | 4 | 4 | 5 | 5 | 5 | 5 | 5 | **33** |
| 3 | Verified-AI answers | 5 | 4 | 5 | 4 | 5 | 4 | 5 | **32** |
| 4 | IFCAM cockpit | 5 | 4 | 3 | 4 | 5 | 4 | 4 | **29** |
| 7 | Audit chain | 3 | 2 | 4 | 5 | 5 | 5 | 4 | **28** |
| 6 | Data-quality cockpit | 4 | 3 | 3 | 5 | 5 | 4 | 4 | **28** |
| 5 | Manager action center | 4 | 4 | 2 | 5 | 4 | 5 | 4 | **28** |
| 8 | Risk horizon | 4 | 3 | 4 | 4 | 4 | 4 | 3 | 26 |
| 9 | Path nudges | 3 | 3 | 2 | 5 | 5 | 5 | 3 | 26 |
| 10 | NL KPI filter | 3 | 3 | 4 | 3 | 3 | 4 | 3 | 23 |

## 4. Top five recommendations
1. **Compliance time machine (#2)**: almost free, given the pure calculator; spectacular in the demo.
2. **Explainable compliance (#1)**: proves rule fidelity down to the source CSV row.
3. **Verified-AI answers (#3)**: turns the mandatory AI into a trust story, including a live injection defence.
4. **IFCAM sync cockpit (#4)**: makes the 24 person-days/year saving tangible.
5. **Tamper-evident audit chain (#7)**: a one-hour security differentiator.

Fallbacks if time is short: #5 Manager action center and #6 Data-quality cockpit (both under 1.5 h and low risk).

**Scheduling rule**: innovations start only after milestone M3 (H16) and only if AT01–AT17 core paths are green (see 24H_EXECUTION_PLAN.md).
