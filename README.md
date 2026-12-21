# Radio Mennica

Radio and clan tools created for the Mennica clan. Anyone can use the radio and local tools. Audio playback is on https://miednica.site, not inside RuneLite.

Features: radio titles, live progress and SKIP voting; website pairing with automatic character nickname and unpairing by unchecking the same setting; voluntary Party Finder with organizer world (hidden in PvP worlds), local chat recruitment controls; local Clan Chat filtering; announcement board with clan events and coffer; optional reporting of system drop, raid, pet and collection log achievements for the configured clan; manual Share screenshot for one's own achievements.

## Configuration

Enable the plugin and set the radio URL to https://miednica.site. Log into the game, check Connect to Mennica website, turn on the website radio and confirm pairing. The checkbox remains checked after successful pairing. Uncheck to revoke the token and release the website nickname. Existing pairing tokens that predate this checkbox consent are revoked; pair again once. New pairings persist across restarts. If offline, revocations retry when the plugin runs again.

For clan achievement reporting, explicitly enable Wysylaj osiagniecia klanu and set the exact in-game clan name (default Polska; confirm or change if needed). The feature ignores ordinary chat and other clans. Share is separately opt-in and requires a manual click for each own achievement. Party Finder and announcement board are optional. To open the board manually, right-click Events in Clan Settings and choose Tablica ogloszen klanu. The native Events action and configured automatic login display are unchanged.

The diagnostic generator remains in the developer branch, not in this release candidate. No automatic game input, world hopping, combat, outgoing game chat or game packet manipulation.

## Documentation

- [User guide (Polish)](docs/INSTRUKCJA-PL.md)
- [Architecture and source map](docs/ARCHITECTURE.md)
- [Complete configuration reference](docs/CONFIGURATION.md)
- [Network endpoints and schedules](docs/NETWORK.md)
- [Privacy disclosure](PRIVACY.md)
- [Plugin Hub review notes](PLUGIN_HUB_REVIEW.md)

 BSD 2-Clause; see THIRD_PARTY_NOTICES.md.


## Paired clan roster synchronization
Pairing enables one complete Polska clan roster snapshot after pairing and once per game login (names and rank titles only). No separate toggle, presence data, periodic server polling or retries. The website accepts writes from every active pairing token; unpairing revokes access. Existing paired users should re-pair to acknowledge the expanded disclosure before release. See docs/CLAN-ROSTER-SYNC.md.
