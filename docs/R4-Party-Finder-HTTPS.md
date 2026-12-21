# R4 — Party Finder HTTPS and D1 demand reduction

Base R3b 9f13618be83c8a645a5a42d535b989202335bcca. Backend A11 deployed source 361a99d0aa8ab4c8a28272a12a45f5dc8f03bc59, src/routes/party-finder.mjs. No backend changes.

Each existing POST list executes CREATE IF NOT EXISTS, owner UPDATE (lease expires in 30 seconds; world updated), DELETE expired, SELECT. Four SQL statements; number of D1 rows read/written must be measured. A passive viewer's UPDATE may modify zero rows.

| Case | R3b HTTPS/min | R4 steady HTTPS/min | Avoided SQL statements/min |
|---|---:|---:|---:|
| Enabled, logged in, panel closed, no party, notifications disabled | 12 | 0 | 48 |
| Background notifications default 20s reminder | 12 | 6 | 24 |
| Background notifications 30s reminder | 12 | 4 | 32 |
| Hidden owner/member (or ambiguous create/join) | 12 | 6 | 24 |
| Open panel | 12 | 12 | 0 |
| Disabled or logged out | 0 | 0 | 0 |

Background notifications select the largest divisor of the reminder interval between 5 and 15 seconds (fallback 5), to preserve relative reminder timing. No reduction if the user requests the fastest 5s reminders. New party discovery in the background can be delayed by up to the selected interval plus scheduler/network time. An open panel uses the prior 5s cadence; if no polling was needed, it resumes immediately at the next local tick. Owner world changes bypass cadence (including privacy redaction to 0). Hidden owner refresh is 10s; long stalls can still cause expiry, as before. Manual create, join, leave, cancel are not throttled. One list queued/in flight; do not stack polls. Logout/opt-out skips network cleanup when this session never possibly joined or created, still attempts cleanup after participation or ambiguous mutation.
 
Tests: verify panel visibility, no-party idle with notifications off/on, fastest 5s reminders, create while hidden and maintain for >60s, join/cancel/leave, re-open, world hop/unsafe world redaction, logout/opt-out, errors; CI pure cadence and existing regression tests. No production traffic sent. Rollback: R3b artifact run 50866672898.
