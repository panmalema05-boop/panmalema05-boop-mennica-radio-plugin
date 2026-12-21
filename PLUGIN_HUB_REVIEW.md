# Full-feature candidate for RuneLite Plugin Hub

Base: party-finder 78d89312b9c73ef8f17a180edd320fa1d6245529. All main user features are preserved, including clan-wide achievement reporting and the native Events action. The clan board is available through a separate right-click menu entry. Developer diagnostics remain in party-finder. This is a candidate, not an accepted Hub release.

- LinkBrowser replaces Desktop.browse. No explicit new Thread. HTTP requests identify the repository, restrict the service origin and do not follow redirects.
- Explicit consent for pairing (including automatic own nickname), reporting, screenshot sharing and other network modules; persistent checkbox and server-side revocation, with retry of pending revocations.
- Clan achievements restricted to configured clan's selected system messages, not just own drops. Own-only screenshot share.
- Organizer world during own voluntary recruitment only; hide PvP/high-risk worlds; minimize other heartbeat fields. No game actions.
- Preserve existing UI, local chat filters, Party Finder buttons and native Events entry. Open the custom announcement board through a separate right-click action (Tablica ogloszen klanu), without intercepting the native Events click. Preserve native Report menu entries.
- Cancel scheduled jobs and module-specific HTTP calls on shutdown; sanitize remote chat text. Migrate color setting to Kolorowy.
- New data-sending features should be disclosed to existing users separately from install-only warning. Proposed warning: This plugin submits your IP address to a 3rd-party server (miednica.site) not controlled or verified by RuneLite developers. Optional features submit character names, recruitment data, clan system achievement messages and manually shared screenshots.

References: https://github.com/runelite/runelite/wiki/Rejected-or-Rolled-Back-Features ; https://github.com/runelite/runelite/wiki/Plugin-Hub-Review ; https://github.com/runelite/example-plugin/blob/master/AGENTS.md ; https://github.com/runelite/plugin-hub/pull/22331 ; https://github.com/runelite/plugin-hub/pull/22366 ; https://github.com/pascalla/clan-chat-webhook

Remaining: manual reviewer approval for clan-wide system achievement export, organizer world and native chat hooks; current warning update; server retention/access control audit; remaining detailed code and backend review, and in-game verification. AI assistance: ChatGPT assisted implementation and documentation. No claim of Hub approval.


## Maintenance pass

Expanded compact Java classes, added class and method responsibility comments, extracted radio startup helpers, and reused one restricted HTTP client per module lifecycle. See docs/ARCHITECTURE.md, docs/CONFIGURATION.md, docs/NETWORK.md and docs/INSTRUKCJA-PL.md. No polling schedules, visible layouts or supported feature categories were intentionally changed. No claim of independent runtime verification.


## Paired clan roster synchronization
Pairing enables one complete Polska clan roster snapshot after pairing and once per game login (names and rank titles only). No separate toggle, presence data, periodic server polling or retries. The website accepts writes from every active pairing token; unpairing revokes access. Existing paired users should re-pair to acknowledge the expanded disclosure before release. See docs/CLAN-ROSTER-SYNC.md.
