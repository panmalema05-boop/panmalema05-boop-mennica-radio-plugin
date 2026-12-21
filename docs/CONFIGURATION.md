# Configuration reference

Settings group: mennica-radio. These are the defaults in MennicaRadioConfig.java; existing saved values may override defaults. The plugin itself is disabled by default.

## Radio settings

| Key | Default | Function |
| --- | --- | --- |
| enabled | true | Allow radio announcement communication when URL is configured |
| serverUrl | empty | Set https://miednica.site; other origins are rejected |
| listenerCountAnnouncementsEnabled | true | Display listener announcements |
| trackTitleAnnouncementsEnabled | true | Display and announce current title |
| discordAnnouncementsEnabled | true | Show new Discord announcement notices |
| trackProgressOverlayEnabled | true | Fill title according to playback progress |
| trackOverlaySkipEnabled | true | Show local SKIP button |
| skipCountEnabled | true | Show current SKIP vote count |
| trackOverlayFontSize | Durza | Title font size: Malenka, Wienksza, Niedurza, Durza |
| trackOverlayFontFamily | SansSerif | Font: SansSerif, Serif, Monospaced, Dialog, RuneScape |
| trackOverlayProgressColor | Zielony | Zolty, Zielony, Niebieski, Kolorowy |
| connectToWebsite | false | Check to pair and consent to nickname sync; uncheck to revoke |

## Chat channels

| Key | Default | Function |
| --- | --- | --- |
| publicChatEnabled | true | Display eligible local radio notices in public chat |
| privateChatEnabled | true | Display eligible local radio notices in private chat |
| clanChatEnabled | true | Display eligible local radio notices in clan chat |

These are local display channels, not outgoing game chat.

## Drop share settings

| Key | Default | Function |
| --- | --- | --- |
| clanAchievementsEnabled | false | Opt in to reporting supported system achievements of the configured clan |
| achievementClanName | Polska | Exact in-game clan name; empty disables reporting |
| dropShareButtonEnabled | false | Separate consent for manual screenshot upload of own achievement |
| dropShareDurationSeconds | 60 (10–120) | Pending Share button duration |

Reporting also requires a pairing token and the current clan name to match. Verify the default clan name against the actual in-game clan.

## Party Finder

| Key | Default | Function |
| --- | --- | --- |
| partyFinderEnabled | false | Enable recruitment API and its disclosure |
| partyFinderNotifications | true | Local recruitment notices and controls when Party Finder is active |
| partyFinderReminderSeconds | 20 (5–3600) | Local reminder spacing |

## Clan Chat filtering

| Key | Default | Function |
| --- | --- | --- |
| clanNickFilterEnabled | true | Offer local filter actions |
| clanNickFilterRemember | false | Keep selection between sessions |
| clanNickFilterOwn | true | Keep own messages visible while filtering |
| clanNickFilterSystem | false | Keep system messages visible while filtering |
| clanNickFilterRoster | true | Add/remove names from clan roster context menu |

## Announcement board

| Key | Default | Function |
| --- | --- | --- |
| announcementBoardEnabled | false | Enable calendar/coffer board and network access |
| announcementBoardOnceDaily | false | Limit automatic opening to once per day |
| announcementBoardAnimation | true | Animate opening |
| announcementBoardEmpty | true | Allow display without events |

## Internal state (not ordinary user settings)

| Key | Purpose |
| --- | --- |
| skipPairingToken | Secret token of confirmed radio pairing |
| pendingPairSecret | Secret of a pending pairing |
| revocationTokens | Pending server revocations persisted for retry |
| partyFinderMutedIds | Local mute identifiers |
| clanNickFilterSavedNames | Local remembered name selection |
| boardX / boardY | Saved announcement board position |
| announcementBoardLastDay | Daily-display tracking |

Do not print secrets in logs or GitHub issues. The color migration maps the older value Teczowy to Kolorowy. Current privacy details are in ../PRIVACY.md.


## Paired clan roster synchronization
Pairing enables one complete Polska clan roster snapshot after pairing and once per game login (names and rank titles only). No separate toggle, presence data, periodic server polling or retries. The website accepts writes from every active pairing token; unpairing revokes access. Existing paired users should re-pair to acknowledge the expanded disclosure before release. See docs/CLAN-ROSTER-SYNC.md.
