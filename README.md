# Radio Mennica

Radio and clan tools created for the Mennica clan. Anyone can use the radio and local tools. Audio playback is on https://miednica.site, not inside RuneLite.

Features: radio titles, live progress and SKIP voting; website pairing with automatic character nickname and unpairing by unchecking the same setting; voluntary Party Finder with organizer world (hidden in PvP worlds), local chat recruitment controls; local Clan Chat filtering; announcement board with clan events and coffer; optional reporting of system drop, raid, pet and collection log achievements for the configured clan; manual Share screenshot for one's own achievements.

## Configuration

Enable the plugin and set the radio URL to https://miednica.site. Log into the game, check Connect to Mennica website, confirm pairing on the website (playback is not required for pairing). The checkbox remains checked after successful pairing. Uncheck to revoke the token and release the website nickname. Existing pairing tokens that predate this checkbox consent are revoked; pair again once. New pairings persist across restarts. If offline, revocations retry when the plugin runs again.

For clan achievement reporting, explicitly enable Wysylaj osiagniecia klanu and set the exact in-game clan name (default Polska; confirm or change if needed). The feature ignores ordinary chat and other clans. Share is separately opt-in and requires a manual click for each own achievement. Party Finder and announcement board are optional. To open the board manually, right-click Events in Clan Settings and choose Tablica ogloszen klanu. The native Events action is unchanged. Automatic display waits until the native OSRS welcome screen is dismissed; it cannot intentionally capture input on that screen. The once-daily option is retained.

The synthetic drop, pet, collection log and KC generator and its configuration are excluded from this release candidate; the original R82 build remains available separately. No automatic game input, world hopping, combat, outgoing game chat or game packet manipulation.

## Documentation

- [User guide (Polish)](docs/INSTRUKCJA-PL.md)
- [Architecture and source map](docs/ARCHITECTURE.md)
- [Complete configuration reference](docs/CONFIGURATION.md)
- [Network endpoints and schedules](docs/NETWORK.md)
- [Privacy disclosure](PRIVACY.md)
- [Plugin Hub review notes](PLUGIN_HUB_REVIEW.md)
- [Plugin Hub update changelog](CHANGELOG-PLUGINHUB-R82.md)

 BSD 2-Clause; see THIRD_PARTY_NOTICES.md.

## Paired clan features

The paired user explicitly clicks **SYNC** in Clan > Settings. The primary Polska ClanSettings roster (including offline members) is read locally; only character names and rank titles are posted with the pairing token as a Bearer credential. The client requires a logged-in member, validates a single owner and unique names, caps the input at 500 members and waits for two identical snapshots, with at most 50 eligible game ticks. No presence, ordinary chat, periodic roster upload, or automatic retry. Another explicit SYNC can be requested after completion. Logout/token change/unpairing reset or cancel work. Any active pairing is permitted to submit a roster by the existing service design; backend authorization, visibility and consent for other members remain review items.

When radio notifications and website pairing are enabled, Boss Week reads supported local GAMEMESSAGE/SPAM kill-count messages for the logged-in character. It sends the pairing token, own character name, boss, cumulative KC and event time to the clan contest service. No combat automation, other players' KC or periodic KC polling. A bounded queue (32) and in-flight guard serialize submissions; the direct endpoint falls back to the existing session + KC endpoints on 404/405/501, with a ten-minute compatibility window. The website determines contest eligibility and credit; this is not proof of game authenticity.

See [review notes](PLUGIN_HUB_REVIEW.md) and [privacy disclosure](PRIVACY.md).
