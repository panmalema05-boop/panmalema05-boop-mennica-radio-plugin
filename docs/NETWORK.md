# Network interface and review notes

Origin: https://miednica.site only. Modules derive restricted clients from RuneLite's injected OkHttpClient once per lifecycle, identify the submission repository (menaakkpp-sys/mennica-radio-plugin) and disable redirects. The shared WebSocket negotiates optional capabilities; unsupported or unhealthy capabilities fall back independently.

| Method / path | Trigger / cadence | Purpose |
| --- | --- | --- |
| WS /api/realtime/plugin-events | While enabled/demand exists; reconnect/backoff and capability negotiation | Shared notifications, coffer, Party Finder revision/lease, paired session, track and SKIP state |
| GET /api/radio/plugin/events-batch | Demand-based HTTP fallback | Combined notification cursors |
| GET /api/radio/plugin/events, listener-events | Legacy fallback: 15 s active/recent, 30 s idle; 5 s backlog | Independent event cursors |
| GET /api/radio/plugin/discord-events | Legacy fallback: 60 s; 5 s backlog | Discord event cursor |
| POST /api/radio/plugin/snapshot | Paired, independent status/track/SKIP demand; coalesces compatible reads | Combined fallback snapshot, version 1 |
| GET /api/radio/plugin/current-track | Legacy fallback: 5 s, 15 s after empty queue | Track state |
| POST /api/radio/plugin/status | Legacy fallback: 5 s fast / 15 s slow, identity change | Paired listener session and changed nickname |
| POST /api/radio/plugin/skip-status | Eligible paired track, 5 s fallback | Vote status |
| POST /api/radio/plugin/pair/start | Explicit connect | Random code, token hash, character name |
| GET /api/radio/plugin/pair/status | Every 2 s while pending | Confirmation via code digest |
| POST /api/radio/plugin/skip | Explicit SKIP | Vote |
| POST /api/radio/plugin/pair/revoke | Queued revocation, 5 s scheduler | Revoke pairing secret |
| POST /api/party-finder | Explicit action; fallback list 5 s visible, 10 s participating, 5–15 s reminders or disabled; healthy push reconciliation 300 s | Recruitment and membership |
| GET /api/clan-coffer | Board loads; 15 s HTTP fallback, 900 s reconciliation while push healthy | Public coffer |
| GET /api/discord/calendar | Board load | Public event list |
| POST /api/clan/roster | Explicit SYNC only | Complete name/rank roster |
| POST /api/boss-week/kc-direct | Supported own KC event | Contest event |
| POST /api/boss-week/session, /api/boss-week/kc | Compatibility fallback (404/405/501) | Resolve round and submit KC |
| POST /api/clan/achievements/events | Selected system event and consent | Record selected achievement |
| POST /api/clan/drops/share | Manual Share on own event | Upload PNG using pairing and share tokens |

Cadences are eligibility checks, not guaranteed network frequencies. The radio scheduler checks demand once per second; a local scheduler check is not a request. WebSocket track refresh is throttled 5/15 s; paired session refresh targets 45 s with 60 s health window; SKIP refresh is rate limited to 5 s and owner lease to 10 s. In-flight guards, connection health, state, failures and capability fallback determine actual traffic. R82 coalesces eligible idle track/status reads without accelerating slower independent status due to a faster track. Snapshot fallback handles HTTP 404/405/501. HTTP errors back off. The candidate does not change these schedules. Board-specific calendar/coffer loading waits until the native welcome screen is dismissed; the existing shared realtime transport may still serve other enabled features. World-ready checks are local and do not send extra requests.

## Data boundary

Public and paired state have independent demand and freshness guards. Private session and vote results are scoped to active token, session revision and track generation. No shared cross-user cache is introduced here. Requests use fixed origin, per-module ownership tags and cancellation. The local debug counter logs only fixed endpoint categories, never query strings or payloads. Server authorization, retention and deletion are outside this client review; see [PRIVACY.md](../PRIVACY.md).

## Roster

The paired user explicitly clicks **SYNC** in Clan > Settings. The primary Polska ClanSettings roster (including offline members) is read locally; only character names and rank titles are posted with the pairing token as a Bearer credential. The client requires a logged-in member, validates a single owner and unique names, caps the input at 500 members and waits for two identical snapshots, with at most 50 eligible game ticks. No presence, ordinary chat, periodic roster upload, or automatic retry. Another explicit SYNC can be requested after completion. Logout/token change/unpairing reset or cancel work. Any active pairing is permitted to submit a roster by the existing service design; backend authorization, visibility and consent for other members remain review items.

## Boss Week

When radio notifications and website pairing are enabled, Boss Week reads supported local GAMEMESSAGE/SPAM kill-count messages for the logged-in character. It sends the pairing token, own character name, boss, cumulative KC and event time to the clan contest service. No combat automation, other players' KC or periodic KC polling. A bounded queue (32) and in-flight guard serialize submissions; the direct endpoint falls back to the existing session + KC endpoints on 404/405/501, with a ten-minute compatibility window. The website determines contest eligibility and credit; this is not proof of game authenticity.
