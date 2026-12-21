# Client data disclosure

All service requests start at https://miednica.site. The server receives IP addresses and is not controlled or verified by RuneLite developers. The client uses RuneLite's injected HTTP client, a repository-identifying User-Agent and disables redirects.

| Feature | Data |
| --- | --- |
| Radio | Read-only event cursors, track and listener state |
| Pairing and SKIP | Random pairing code, token hash/token, own game nickname, track ID and timestamp. Explicit checkbox consent; uncheck revokes the token and nickname. |
| Party Finder | Session token, voluntary action, character name when creating/joining, activity and capacity, current organizer world only during own recruitment, hidden for PvP and high-risk worlds. Recruitment data is visible to other users. |
| Board | Read-only public event and coffer requests |
| Achievement reporting | Explicit opt-in; configured clan's selected system drop/raid/pet/collection log messages, names, item, value, category, source, timestamp, pairing token and event digest. May be published on website and Discord. No ordinary chat feed. |
| Screenshot Share | Separately enabled, manual Share on own achievement only: screenshot PNG, pairing token, achievement ID and share token. Can include visible chat and other screen information. |
| Clan Chat filter | Local configuration only, no network export. |

Unchecking pairing disables local SKIP and reporting immediately; server revocation retries if unavailable. Previously published achievements and screenshots are not removed automatically. Server retention/deletion and access controls require separate operator confirmation. Contact repository issues for privacy questions without sharing private tokens. No RuneScape login credentials are requested or sent.


## Paired clan roster synchronization
Pairing enables one complete Polska clan roster snapshot after pairing and once per game login (names and rank titles only). No separate toggle, presence data, periodic server polling or retries. The website accepts writes from every active pairing token; unpairing revokes access. Existing paired users should re-pair to acknowledge the expanded disclosure before release. See docs/CLAN-ROSTER-SYNC.md.
