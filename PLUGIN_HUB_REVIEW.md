# Radio Mennica — R82 Plugin Hub review candidate

Source baseline: build #86, commit a66d24a0cac71f325908983ade51d400a30d132b (23 December 2026). This branch is a review candidate, not an accepted Hub release. The original source and build are retained separately. Intended submission repository: menaakkpp-sys/mennica-radio-plugin; the User-Agent intentionally identifies that repository.

## Features and data flow

- Browser-based radio: RuneLite displays playback/notifications and allows voluntary SKIP voting. It does not play audio or automate game actions.
- Pairing: explicit checkbox, separate browser confirmation, own nickname, random pairing secret; unchecking clears local pairing and queues revocation. No game login credentials. Pairing is not Jagex identity verification.
- Clan roster: The paired user explicitly clicks **SYNC** in Clan > Settings. The primary Polska ClanSettings roster (including offline members) is read locally; only character names and rank titles are posted with the pairing token as a Bearer credential. The client requires a logged-in member, validates a single owner and unique names, caps the input at 500 members and waits for two identical snapshots, with at most 50 eligible game ticks. No presence, ordinary chat, periodic roster upload, or automatic retry. Another explicit SYNC can be requested after completion. Logout/token change/unpairing reset or cancel work. Any active pairing is permitted to submit a roster by the existing service design; backend authorization, visibility and consent for other members remain review items.
- Boss Week: When radio notifications and website pairing are enabled, Boss Week reads supported local GAMEMESSAGE/SPAM kill-count messages for the logged-in character. It sends the pairing token, own character name, boss, cumulative KC and event time to the clan contest service. No combat automation, other players' KC or periodic KC polling. A bounded queue (32) and in-flight guard serialize submissions; the direct endpoint falls back to the existing session + KC endpoints on 404/405/501, with a ten-minute compatibility window. The website determines contest eligibility and credit; this is not proof of game authenticity.
- Party Finder: disabled by default; random per-instance session token, voluntary create/join/leave/cancel; own name on create/join, selected activity/capacity, and organizer world only on creation or during owned recruitment. The world is withheld for PvP, high-risk, bounty, PvP arena and seasonal worlds. Recruitment notices and UI actions are local; no automatic game chat, hopping or action. Shared realtime revision and lease reduce list polling; HTTP fallback remains.
- Achievements: disabled by default; paired user selects the exact clan, and only DROP, RAID_DROP, PET_DROP and COLLECTION_LOG system events are eligible. Includes achievements of other clan members, not just the local player. The service receives own/reporting name, achievement player name, selected sanitized message, parsed item/value/source/category, timestamp, event digest and pairing token. No general chat export. Website/Discord publication is possible.
- Screenshot sharing: separate opt-in and explicit click for each own achievement; matching pending share ID/token; screenshots may contain visible chat and other screen information. No background screenshot feed.
- Announcement board: optional read-only calendar and active clan coffer; local clan chat filter sends nothing. Native Events action preserved.

## Changes specifically for review

- Removed the developer-only synthetic drop/raid/pet/collection log/KC generator, its overlay, setting and input hooks. Genuine events and production feature handlers remain.
- Corrected roster consent warning and source comments to describe the actual manual SYNC action, not an automatic upload.
- Removed raw Boss Week server rejection body from debug logging; retained HTTP status.
- Updated network, architecture and privacy documentation to R82 and preserved the fixed origin, User-Agent, API compatibility, and fallback behavior.

## Reviewer checklist / open questions

The roster includes offline members and can be uploaded by any active pairing user. Clan-wide achievement export also includes other members. Please review these data scopes, disclosures, the organizer world policy, game chat hooks and automatic own KC reporting. We are retaining these features for this review and will adjust them if requested. Do not treat pairing as consent from every clan member. Existing users should re-pair to acknowledge expanded disclosure. Server-side authorization/retention/access/deletion and live regression verification are not certified by this client-only pass.

Proposed Plugin Hub warning: This plugin submits your IP address to an independent third-party server (miednica.site) not controlled or verified by RuneLite developers. Optional features submit character names, clan roster names and ranks, boss kill counts, recruitment data, selected clan system achievement messages and manually shared screenshots.

See [privacy](PRIVACY.md), [network](docs/NETWORK.md), [architecture](docs/ARCHITECTURE.md) and [roster details](docs/CLAN-ROSTER-SYNC.md).

References: https://github.com/runelite/runelite/wiki/Rejected-or-Rolled-Back-Features ; https://github.com/runelite/runelite/wiki/Plugin-Hub-Review ; https://github.com/runelite/plugin-hub/pull/22576

No claim of Hub approval. This preparation does not update the existing Plugin Hub pull request or production backend.
