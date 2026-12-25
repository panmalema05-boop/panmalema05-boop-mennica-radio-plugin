# Radio Mennica — Architecture and maintenance guide

This guide describes the full-feature Plugin Hub candidate. It is not a statement that RuneLite has accepted the current version. All Java production code is in `src/main/java/com/mennica/radio/`.

## 1. Project boundaries

The plugin is a RuneLite client extension, not an audio player or game automation system. The browser plays the music; the website owns the radio queue, vote state, recruitment roster, achievements and screenshots. The plugin reads state and exposes voluntary user actions. It displays locally generated chat notices; it does not transmit those notices as game chat.

```mermaid
flowchart TD
    RL[RuneLite events and APIs] --> Main[MennicaRadioPlugin]
    Main --> Radio[Radio polling and overlay]
    Main --> Ach[ClanAchievementManager]
    Main --> Party[PartyFinderManager]
    Main --> Board[AnnouncementBoardManager]
    Main --> Filter[ClanChatFilterManager]
    Ach --> Parser[Classifier / Sanitizer / Parser]
    Board --> Skin[QuestJournalSkin / QuestParchmentRenderer]
    Party --> Layout[PartyPanelLayout]
    Radio --> Net[MennicaNetwork]
    Ach --> Net
    Party --> Net
    Board --> Net
    Net --> Web[HTTPS miednica.site]
    Filter --> Local[Local chat display only]
    Config[MennicaRadioConfig] -.-> Main
    Config -.-> Ach
    Config -.-> Party
    Config -.-> Board
    Config -.-> Filter
```

## 2. Source map — main review entry points

| Class | Responsibility | Main methods / integration points |
| --- | --- | --- |
| MennicaRadioPlugin | Plugin lifecycle and radio coordinator | startUp/shutDown; restoreRadioSettings; registerTrackMouseListener; startRadioPolling; onConfigChanged; startPairing, pollPairingStatus, pollPairedBrowserStatus; disconnectRadio, queueRevocation, pollRevocations; submitSkipVote; radio feed polling; TrackOverlay |
| MennicaRadioConfig | User settings, defaults, warnings, hidden pairing secrets | ConfigItem/ConfigSection declarations; stable keys; see CONFIGURATION.md |
| MennicaNetwork | Network origin, client policy, request tagging | serverBase, client, request, cancelCalls |
| ClanAchievementManager | Clan system-message reporting and manual screenshot sharing | onChatMessage, onScreenshotTaken, captureNextDrop, onPrivacySettingsChanged; DropShareOverlay, PendingDrop |
| ClanSystemMessageClassifier | Pure phrase classification | classify; SystemMessageType enum |
| MessageSanitizer | Normalize markup and numeric placeholders | sanitize, resolveVariables, formatValue |
| RareDropMessageParser | Parse common and raid-drop formats | parseClanDrop, parseClanRaidDrop; RareDrop value object |
| PartyFinderManager | Recruitment, sidebar and local interactive chat lines | start/stop, buildSidebar, submit, call, request, publish, announce, onScriptPostFired, removeNotifications, clearNotifications, hide, render |
| PartyPanelLayout | Width-first Swing layout | Stack.heightFor/doLayout; Row.heightFor; height |
| ClanChatFilterManager | Local visibility filter and roster/chat context menus | start/stop, toggle, save/restore/clear, onConfigChanged, onGameStateChanged, onMenuOpened, onScriptCallbackEvent |
| AnnouncementBoardManager | Calendar/coffer, login policy and parchment overlay | start/stop, updateSession, poll, fetchCoffer, load, onMenuOpened, onClientTick, paintBoard, isWorldReady, acceptsInput, clearInput, scrollbar and hit regions |
| QuestJournalSkin | Decode existing journal graphics and font data | Definition.read, load, drawGraphic; BitmapFont.load/width/draw |
| QuestParchmentRenderer | Local software render of cached parchment model | render, averageTexture, shade, hsl, triangle and color conversion helpers |
| ClanRosterSync | Manual paired roster upload | requestSync, tick, checkedSnapshot |
| BossWeekManager | Own KC reporting | onChatMessage, drain, submitDirect, submitLegacy |
| PluginNotificationSocket | Shared realtime notification transport | capability negotiation, session / track / skip / party / coffer state, recovery |
| RadioEventPolling / RadioTrackPolling / RadioPairingStatusCadence / RadioSkipStatusCadence / RadioPollingDemand | Independent cadence and snapshot coalescing | demand and attempt tracking |
| PartyFinderPolling | Conditional recruitment refresh | intervalSeconds, isDue |
| MennicaRadioLauncher | Standalone development entry point | main; loads the plugin in a development RuneLite instance |

## 3. Lifecycle and threads

`MennicaRadioPlugin.startUp` initializes its restricted HTTP client, restores settings, installs the track overlay, starts the feature managers, registers radio mouse input and schedules polling. Shutdown marks the module inactive, cancels scheduled work, stops managers, cancels tagged calls and removes the overlay and mouse listener. Each manager owns its local state and cleanup.

| Execution context | Work |
| --- | --- |
| RuneLite client thread | Read player, world and clan state; receive game/chat events; update message nodes and game-facing state |
| Radio scheduled executor | Trigger periodic polls; each feed uses its own in-flight guard |
| Party Finder executor | Submit recruitment operations; serialize synchronous HTTP requests |
| Announcement executor | Fetch calendar/coffer; results dispatched back with a session epoch check |
| OkHttp callbacks | Parse radio/achievement responses; guard current lifecycle and pairing; dispatch client-side UI work |
| Swing EDT | Build/render recruitment sidebar and Swing components |
| Overlay rendering/input | Paint local overlays, maintain hit regions and process explicit plugin UI actions |

The shared network helper derives a redirect-disabled client from RuneLite's injected client **once per network module startup**. It inherits the underlying dispatcher, connection pool and TLS configuration. It does not globally close the dispatcher or connection pool, since other RuneLite code may use them. Owner tags allow selective cancellation. The R82 baseline includes demand-based polling and shared realtime transport; see NETWORK.md for actual cadences.

## 4. Radio and pairing

The browser is the source of playback state. The shared realtime transport and HTTP fallback feed the title, position, duration, current track identifier, playback start, listener count and skip votes into the local overlay. The overlay interpolates the progress using the most recently received state. Track announcements are local; a stored message node permits updating the displayed vote count.

Connection state:
1. User checks Connect to Mennica website while logged in. A cryptographically random code and token are generated, and the token hash plus character name and code are submitted.
2. The browser confirmation page opens using LinkBrowser. Polling observes confirmation for that exact request. The token is stored and the checkbox stays checked.
3. Paired status uses the token and sends a changed character name. Skip requires the active paired listener and current track.
4. Unchecking clears local pairing immediately and queues token revocation. The backend removes the pairing and assigned nickname after successful revocation. Offline requests retry while the plugin is active.
5. The previous token format is migrated by revoking an old pairing without the new explicit checkbox state. Re-pair once after migration.

Do not log pairing codes, token values, or screenshot share tokens. Pairing is application authentication, not Jagex identity verification.

## 5. Clan achievements

```text
CLAN_MESSAGE -> opt-in + paired checkbox + configured clan check
             -> classify supported system category
             -> sanitize/parse player, item, value, source and timestamp
             -> POST achievement with event digest and pairing token
             -> server records event (including other clan members)
             -> only own achievement + share consent + server token
             -> pending Share overlay
             -> explicit Share click -> ImageCapture -> matching ScreenshotTaken -> upload
```

The classifier recognizes additional system categories, but the reporting manager accepts only DROP, RAID_DROP, PET_DROP and COLLECTION_LOG. The raw transmitted message is the selected sanitized achievement message; ordinary chat is not uploaded as a feed. The local name check controls screenshot eligibility, **not** which clan member's achievement is reported. The synthetic generator and its overlay are excluded from this candidate. Only real event-handling paths remain.

## 6. Party Finder

A random session token identifies one instance. Voluntary create and join operations send the character name; create also sends activity/capacity. The organizer's current world is sent only on create or while owning an active recruitment, except PvP, high-risk and other explicitly excluded world types. List refresh updates recruitment state; cancel and leave remove memberships. The website enforces a single membership by token/name.

The sidebar is rendered from the server snapshot using width-first Stack/Row layout. For each local recruitment notice the manager tracks a unique marker plus the actual MessageNode. Script-post processing locates marked rows and associates the check/cross icons with hit regions. The check joins; the cross removes tracked notices and mutes that recruitment without removing sidebar access. Notification disable clears tracked notices, not other clan messages. The original game chat server is not involved.

## 7. Local Clan Chat filter

Selected names are normalized and stored in a local allow-list. PPM actions add/remove a name from supported own-clan chat rows or the clan roster. The chatFilterCheck callback affects display only, leaving chat history intact. Options retain own and system messages; a clear overlay resets the filter. With remember disabled the list clears on logout. The manager has no HTTP dependency.

## 8. Announcement board

The board fetches public Discord calendar and coffer data independently; the coffer can refresh while the board is open. Session epochs prevent a late response from opening a board for a previous login. The login policy supports every login, once daily, and display when there are no events. Right-click Clan Settings > Events > Tablica ogloszen klanu opens the overlay without consuming the native Events action.

The automatic opening boundary is the actual game world, not LOGGED_IN alone. The client thread checks the native WelcomeScreen.UNIVERSE widget and local-player state; automatic polling, manual opening, asynchronous completion and rendering are gated. Input reads the volatile readiness published by client ticks. Input and hit geometry are cleared under the hits monitor on close or loss of readiness; frame/header hit regions are assigned only after the background draws successfully. The login epoch and once-daily policy remain separate from world-hop handling. No cadence or endpoint changes.

QuestJournalSkin reads journal definitions from the installed game cache, supports sprite/model backgrounds, and caches fonts and artwork. QuestParchmentRenderer projects the cached model into an image with its own depth buffer, without changing quest widgets or global rasterizer state. Overlay drawing handles page navigation, scrolling, dragging, hit regions and validated Discord links.

## 9. Maintaining the code

- Preserve user-visible config keys, layout, colors, data scope and polling schedules unless the maintainer approves a change.
- Keep RuneLite game-state access on the client thread and network I/O off it; use Swing EDT for sidebar updates.
- Use MennicaNetwork for requests. Do not follow redirects or send credentials to other origins.
- Never simulate achievement messages in production; retain developer diagnostics only in the developer branch.
- Do not call game action APIs to implement recruitment, radio or notifications.
- Review the upstream requirements and existing Hub warning before a release. See ../PLUGIN_HUB_REVIEW.md and ../PRIVACY.md.
- Existing build workflow uses Java 11 and Gradle 8.7. It creates mennica-radio.jar. The development launcher is not the Hub entry point.

## 10. Clan roster and Boss Week

The paired user explicitly clicks **SYNC** in Clan > Settings. The primary Polska ClanSettings roster (including offline members) is read locally; only character names and rank titles are posted with the pairing token as a Bearer credential. The client requires a logged-in member, validates a single owner and unique names, caps the input at 500 members and waits for two identical snapshots, with at most 50 eligible game ticks. No presence, ordinary chat, periodic roster upload, or automatic retry. Another explicit SYNC can be requested after completion. Logout/token change/unpairing reset or cancel work. Any active pairing is permitted to submit a roster by the existing service design; backend authorization, visibility and consent for other members remain review items.

When radio notifications and website pairing are enabled, Boss Week reads supported local GAMEMESSAGE/SPAM kill-count messages for the logged-in character. It sends the pairing token, own character name, boss, cumulative KC and event time to the clan contest service. No combat automation, other players' KC or periodic KC polling. A bounded queue (32) and in-flight guard serialize submissions; the direct endpoint falls back to the existing session + KC endpoints on 404/405/501, with a ten-minute compatibility window. The website determines contest eligibility and credit; this is not proof of game authenticity.
