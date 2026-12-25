# Plugin Hub PR #22576 — proposed update (R82)

This update replaces the previously submitted source with the optimized R82 candidate based on build #86 (a66d24a0cac71f325908983ade51d400a30d132b). It preserves the radio and clan features while making the client easier to review.

## Features and network efficiency
- Shared realtime transport for radio notifications, track/playback, paired status, SKIP, Party Finder and coffer, with independent capability negotiation and HTTP fallback.
- Demand-based radio snapshots, independent refresh schedules and coalescing of compatible track/status reads, including idle reads; no acceleration of slower independent status polling.
- Reduced idle polling with adaptive event and recruitment cadence, in-flight guards, retry backoff and stable legacy endpoints.
- Boss Week reports the current character's supported cumulative KC messages; direct submission with legacy session/KC fallback.
- Manual paired Clan Settings SYNC submits only names and rank titles from the Polska clan roster, including offline members.
- Voluntary Party Finder recruitment with limited organizer world disclosure; optional clan system achievement reporting and manual own-achievement screenshot sharing remain available.
- Existing calendar/coffer board, local chat filter, radio overlays, pairing and SKIP behavior retained.

## Review and privacy preparation
- Removed the in-client synthetic achievement/KC generator, its overlay and setting; real event handling is retained.
- Corrected the pairing warning to describe manual clan roster upload and documented Boss Week, roster, party recruitment and achievement data.
- Updated source comments, privacy disclosure, network schedules and architecture notes; avoided logging raw Boss Week rejection bodies.
- Fixed service origin, repository-identifying User-Agent and redirect restrictions remain unchanged.
- No changes to the game, live backend or main branch. The candidate is not yet a Plugin Hub approval; clan-wide data and backend policies remain subject to reviewer feedback.

See PLUGIN_HUB_REVIEW.md, PRIVACY.md and docs/NETWORK.md for the full review notes. The original build #86 remains available as a rollback/reference point.

## Announcement board fix
- Delay automatic board opening until the native OSRS welcome screen is dismissed; guard rendering, input and asynchronous load completion. Clear stale hit regions and drag/scroll state on close or loss of world readiness. No backend or polling cadence changes.

## Verification
- Java 11 / Gradle 8.7 compilation, existing automated tests, JAR verification and artifact upload passed in [GitHub Actions](https://github.com/panmalema05-boop/panmalema05-boop-mennica-radio-plugin/actions/runs/51808530743).
- The maintainer reported that the welcome-screen fix appeared to work in RuneLite (25 December 2026). Full in-game regression verification is not claimed.
- Tested source: f5bd0842a72c1da396d9a5bca2f8d9d196c82fa6. The isolated CI trigger commit 735a139aa7ece2eb6896eb0aa4d9e227a353206b changes only a Markdown build-request note relative to that source.
