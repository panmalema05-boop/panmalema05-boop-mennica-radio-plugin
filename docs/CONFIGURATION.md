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
| connectToWebsite | false | Check to pair and consent to nickname sync, supported own Boss Week KC reports and manual clan roster upload; uncheck to revoke |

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

## Paired features

The paired user explicitly clicks **SYNC** in Clan > Settings. The primary Polska ClanSettings roster (including offline members) is read locally; only character names and rank titles are posted with the pairing token as a Bearer credential. The client requires a logged-in member, validates a single owner and unique names, caps the input at 500 members and waits for two identical snapshots, with at most 50 eligible game ticks. No presence, ordinary chat, periodic roster upload, or automatic retry. Another explicit SYNC can be requested after completion. Logout/token change/unpairing reset or cancel work. Any active pairing is permitted to submit a roster by the existing service design; backend authorization, visibility and consent for other members remain review items.

When radio notifications and website pairing are enabled, Boss Week reads supported local GAMEMESSAGE/SPAM kill-count messages for the logged-in character. It sends the pairing token, own character name, boss, cumulative KC and event time to the clan contest service. No combat automation, other players' KC or periodic KC polling. A bounded queue (32) and in-flight guard serialize submissions; the direct endpoint falls back to the existing session + KC endpoints on 404/405/501, with a ten-minute compatibility window. The website determines contest eligibility and credit; this is not proof of game authenticity.
