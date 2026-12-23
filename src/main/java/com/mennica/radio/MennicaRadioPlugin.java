package com.mennica.radio;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.inject.Provides;
import net.runelite.client.util.LinkBrowser;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint.CycleMethod;
import java.awt.Paint;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;
import java.util.LinkedHashSet;
import java.io.IOException;
import java.text.Normalizer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.inject.Inject;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.MenuEntry;
import net.runelite.api.MessageNode;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.MenuEntryAdded;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.ScreenshotTaken;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.RequestBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.runelite.client.util.Text;

/**
 * Entry point and radio coordinator. Owns plugin lifecycle, pairing, revocation, radio polling and the track overlay; delegates clan features to their managers. Game state and chat changes use ClientThread. Network callbacks must respect the current pairing and running flag.
 */
@PluginDescriptor(
    name = "Radio Mennica",
    description = "Radio, voluntary clan recruitment, announcements, and local chat tools for the Mennica clan"
)
public class MennicaRadioPlugin extends Plugin
{
    private static final Logger log = LoggerFactory.getLogger(MennicaRadioPlugin.class);
    private static final String CHAT_SENDER = "Radio Mennica";
    private static final String OPEN_WEBSITE_OPTION = "~Otworz strone Mennicy~";
    private static final String FIRST_LISTENER_WEBSITE_OPTION = "Otworz Mennice";
    private static final String FIRST_LISTENER_MESSAGE =
        "Ktos rozkreca imprezke na Miednicy! PPM > Otworz Mennice!";
    private static final String WEBSITE_URL = "https://miednica.site";

    @Inject private Client client;
    @Inject private ClientThread clientThread;
    @Inject private MennicaRadioConfig config;
    @Inject private ConfigManager configManager;
    @Inject private OverlayManager overlayManager;
    @Inject private MouseManager mouseManager;
    @Inject private OkHttpClient httpClient;
    // Reuse the restricted client throughout this module's active lifecycle.
    private OkHttpClient serviceHttp;
    @Inject private Gson gson;
    @Inject private ClanAchievementManager clanAchievementManager;
    @Inject private BossWeekManager bossWeekManager;
    @Inject private ClanRosterSync clanRosterSync;
    @Inject private PartyFinderManager partyFinderManager;
    @Inject private AnnouncementBoardManager announcementBoardManager;
    @Inject private ClanChatFilterManager clanChatFilterManager;

    private ScheduledExecutorService scheduler;
    private final java.util.List<java.util.concurrent.ScheduledFuture<?>> scheduledTasks = new java.util.ArrayList<>();
    private volatile boolean running;
    private final AtomicBoolean requestInFlight = new AtomicBoolean(false);
    private final PluginNotificationSocket notificationSocket = new PluginNotificationSocket();
    private volatile boolean notificationBatchSupported;
    private final AtomicBoolean combinedEventsInFlight = new AtomicBoolean(false);
    private final RadioEventPolling combinedRadioPolling = new RadioEventPolling(false);
    private final RadioEventPolling combinedDiscordPolling = new RadioEventPolling(true);
    private volatile boolean legacyEventTransport;
    private volatile int notificationFailures;
    private volatile long notificationFailureAt;

    private void notificationFailed()
    {
        notificationFailureAt = System.nanoTime();
        notificationFailures = Math.min(4, notificationFailures + 1);
    }
    private int combinedDemandMask;
    private final RadioEventPolling radioEventPolling = new RadioEventPolling(false);
    private final RadioEventPolling listenerEventPolling = new RadioEventPolling(false);
    private final RadioEventPolling discordEventPolling = new RadioEventPolling(true);
    private volatile long lastEventId = -1L;
    private volatile long lastListenerEventId = -1L;
    private final AtomicBoolean listenerRequestInFlight = new AtomicBoolean(false);
    private volatile long lastDiscordEventId = -1L;
    private final AtomicBoolean discordRequestInFlight = new AtomicBoolean(false);
    private volatile String lastTrackKey = null;
    private volatile boolean observedEmptyQueue = false;
    private final AtomicBoolean snapshotInFlight = new AtomicBoolean(false);
    private volatile boolean snapshotLegacy;
    private volatile int snapshotFailures;
    private volatile long snapshotFailureAt;
    private volatile boolean snapshotFallbackReset;
    private final AtomicBoolean trackRequestInFlight = new AtomicBoolean(false);
    // Scheduler-thread owned; only actual current-track attempts advance the cadence.
    private long lastTrackRequestNanos = RadioTrackPolling.NEVER;
    private volatile String pairingToken = "";
    private volatile String radioPlayerNick = "";
    private volatile String lastReportedNick = "";
    private volatile String lastReportedToken = "";
    private volatile boolean pairedBrowserActive = false;
    private volatile String pendingPairCode = null;
    private volatile String pendingPairToken = null;
    private volatile long pendingPairStartedAt = 0L;
    private final AtomicBoolean revokeInFlight = new AtomicBoolean(false);
    private final AtomicBoolean pairRequestInFlight = new AtomicBoolean(false);
    private final AtomicBoolean pairStatusInFlight = new AtomicBoolean(false);
    private final AtomicBoolean browserStatusInFlight = new AtomicBoolean(false);
    private final RadioPairingStatusCadence browserStatusCadence = new RadioPairingStatusCadence();
    private final AtomicBoolean skipRequestInFlight = new AtomicBoolean(false);
    private final AtomicBoolean skipStatusInFlight = new AtomicBoolean(false);
    private final RadioSkipStatusCadence skipStatusCadence = new RadioSkipStatusCadence();
    private final java.util.concurrent.atomic.AtomicLong skipVoteGeneration = new java.util.concurrent.atomic.AtomicLong();
    private volatile int currentSkipVotes = 0;
    private volatile int currentSkipListeners = 0;
    private volatile boolean currentTrackSkipVoted = false;
    private volatile String skipStatusTrackKey = null;
    private volatile MessageNode trackAnnouncementClanMessage = null;
    private volatile String currentTrackTitle = "";
    private volatile String currentVideoId = "";
    private volatile long currentTrackStartedAt = 0L;
    private volatile double currentTrackDuration = 0D;
    private volatile double currentTrackPosition = 0D;
    private volatile boolean currentTrackPlaying = false;
    private volatile long currentTrackProgressUpdatedAt = 0L;
    private volatile long trackOverlayVisibleUntil = 0L;
    private TrackOverlay trackOverlay;
    private RareDropDiagnosticOverlay rareDropDiagnosticOverlay;
    private final Deque<String> rareDropDiagnostics = new LinkedList<>();
    private final Set<String> simulatedClanMessages = new LinkedHashSet<>();
    private MouseAdapter overlayMouseListener;
    private static final SecureRandom secureRandom = new SecureRandom();

    /** Restore settings, install local UI, and start owned polling tasks. */
    @Override
    protected void startUp()
    {
        serviceHttp = MennicaNetwork.client(httpClient);
        running = true;
        lastTrackRequestNanos = RadioTrackPolling.NEVER;
        browserStatusCadence.reset();
        snapshotLegacy = false;
        snapshotFailures = 0;
        snapshotFallbackReset = false;
        notificationSocket.reset();
        notificationBatchSupported = false;
        combinedEventsInFlight.set(false);
        legacyEventTransport = false;
        notificationFailures = 0;
        combinedDemandMask = 0;
        combinedRadioPolling.reset();
        combinedDiscordPolling.reset();
        radioEventPolling.reset();
        listenerEventPolling.reset();
        discordEventPolling.reset();
        skipStatusCadence.reset();
        skipVoteGeneration.incrementAndGet();
        observedEmptyQueue = false;
        restoreRadioSettings();
        trackOverlay = new TrackOverlay();
        overlayManager.add(trackOverlay);
        rareDropDiagnosticOverlay = new RareDropDiagnosticOverlay();
        overlayManager.add(rareDropDiagnosticOverlay);
        clanAchievementManager.startUp();
        bossWeekManager.start();
        clanRosterSync.start();
        partyFinderManager.setPartySocket(notificationSocket);
        partyFinderManager.start();
        announcementBoardManager.setCofferSocket(notificationSocket);
        announcementBoardManager.start();
        clanChatFilterManager.start();
        registerTrackMouseListener();
        startRadioPolling();
    }

    /** Migrate the existing color and pairing configuration before starting the feature modules. */
    private void restoreRadioSettings()
    {
        if ("Teczowy".equals(configManager.getConfiguration("mennica-radio", "trackOverlayProgressColor")))
        {
            configManager.setConfiguration("mennica-radio", "trackOverlayProgressColor", "Kolorowy");
        }
        pairingToken = configManager.getConfiguration("mennica-radio", "skipPairingToken");
        if (pairingToken == null)
        {
            pairingToken = "";
        }
        // Old pairing predates the new explicit checkbox consent. Revoke it once.
        if (!config.connectToWebsite() && !pairingToken.isEmpty()) disconnectRadio();
        String abandoned = configManager.getConfiguration("mennica-radio","pendingPairSecret");
        if (abandoned != null && !abandoned.isEmpty()) {
            queueRevocation(abandoned);
            configManager.unsetConfiguration("mennica-radio","pendingPairSecret");
            if (pairingToken.isEmpty()) configManager.setConfiguration("mennica-radio","connectToWebsite",false);
        }
        if (config.connectToWebsite() && pairingToken.isEmpty()) configManager.setConfiguration("mennica-radio","connectToWebsite",false);
    }

    /** Install only the mouse actions owned by the radio overlay. */
    private void registerTrackMouseListener()
    {
        overlayMouseListener = new MouseAdapter()
        {
            private boolean skipMousePressed;
            private boolean diagnosticPanelPressed;
            private int diagnosticButtonPressed = -1;

            @Override
            public MouseEvent mousePressed(MouseEvent event)
            {
                diagnosticPanelPressed = rareDropDiagnosticOverlay != null
                    && rareDropDiagnosticOverlay.isPointInside(event.getPoint());
                int diagnosticButton = rareDropDiagnosticOverlay == null
                    ? -1 : rareDropDiagnosticOverlay.getTestButtonAt(event.getPoint());
                if (diagnosticPanelPressed)
                {
                    diagnosticButtonPressed = diagnosticButton;
                    event.consume();
                }
                else if (trackOverlay != null && trackOverlay.isSkipButtonAt(event.getPoint()))
                {
                    skipMousePressed = true;
                    event.consume();
                }
                return event;
            }

            @Override
            public MouseEvent mouseReleased(MouseEvent event)
            {
                if (diagnosticPanelPressed)
                {
                    int pressed = diagnosticButtonPressed;
                    diagnosticPanelPressed = false;
                    diagnosticButtonPressed = -1;
                    event.consume();
                    boolean activate = pressed >= 0 && event.getButton() == MouseEvent.BUTTON1
                        && rareDropDiagnosticOverlay != null
                        && rareDropDiagnosticOverlay.getTestButtonAt(event.getPoint()) == pressed;
                    if (activate)
                    {
                        final int button = pressed;
                        clientThread.invoke(() -> {
                            if (button == 5)
                            {
                                clearRareDropDiagnostics();
                            }
                            else
                            {
                                runDiagnosticSimulation(button);
                            }
                        });
                    }
                }
                else if (skipMousePressed)
                {
                    event.consume();
                    boolean activate = event.getButton() == MouseEvent.BUTTON1
                        && trackOverlay != null && trackOverlay.isSkipButtonAt(event.getPoint());
                    skipMousePressed = false;
                    if (activate)
                    {
                        clientThread.invoke(MennicaRadioPlugin.this::submitSkipVote);
                    }
                }
                return event;
            }

            @Override
            public MouseEvent mouseClicked(MouseEvent event)
            {
                if ((rareDropDiagnosticOverlay != null
                    && rareDropDiagnosticOverlay.isPointInside(event.getPoint()))
                    || (trackOverlay != null && trackOverlay.isSkipButtonAt(event.getPoint())))
                {
                    event.consume();
                }
                return event;
            }
        };
        mouseManager.registerMouseListener(overlayMouseListener);
    }

    /** Coordinated radio snapshot with independent demand and legacy fallback. */
    private void startRadioPolling()
    {
        scheduler = Executors.newSingleThreadScheduledExecutor();
        scheduledTasks.add(scheduler.scheduleWithFixedDelay(this::pollNotificationFeeds, 3L,
            1L, TimeUnit.SECONDS));
        scheduledTasks.add(scheduler.scheduleWithFixedDelay(this::pollRadioSnapshot, 2L,
            1L, TimeUnit.SECONDS));
        scheduledTasks.add(scheduler.scheduleWithFixedDelay(this::pollPairingStatus, 1L, 2L, TimeUnit.SECONDS));
        scheduledTasks.add(scheduler.scheduleWithFixedDelay(this::pollRevocations, 4L, 5L, TimeUnit.SECONDS));
    }

    /** Stop producers first, remove UI/listeners, and cancel only this module's requests. */
    @Override
    protected void shutDown()
    {
        running = false;
        notificationSocket.stop();
        for (java.util.concurrent.ScheduledFuture<?> task : scheduledTasks) task.cancel(false);
        scheduledTasks.clear();
        clanChatFilterManager.stop();
        announcementBoardManager.stop();
        partyFinderManager.stop();
        clanAchievementManager.shutDown();
        bossWeekManager.stop();
        clanRosterSync.stop();
        clientThread.invoke(() -> { if (rosterSyncButton != null) { rosterSyncButton.setHidden(true); rosterSyncButton.setOnOpListener((Object[]) null); } rosterSyncButton = null; rosterSyncParent = null; });
        if (scheduler != null)
        {
            scheduler.shutdownNow();
            scheduler = null;
        }
        MennicaNetwork.cancelCalls(httpClient, this);
        if (pendingPairToken != null) queueRevocation(pendingPairToken);
        pendingPairCode = null;
        pendingPairToken = null;
        pairedBrowserActive = false;
        revokeInFlight.set(false);
        pairRequestInFlight.set(false);
        pairStatusInFlight.set(false);
        browserStatusInFlight.set(false);
        skipRequestInFlight.set(false);
        skipStatusInFlight.set(false);
        if (trackOverlay != null)
        {
            overlayManager.remove(trackOverlay);
            trackOverlay = null;
        }
        if (rareDropDiagnosticOverlay != null)
        {
            overlayManager.remove(rareDropDiagnosticOverlay);
            rareDropDiagnosticOverlay = null;
        }
        clearRareDropDiagnostics();
        synchronized (simulatedClanMessages)
        {
            simulatedClanMessages.clear();
        }
        if (overlayMouseListener != null)
        {
            mouseManager.unregisterMouseListener(overlayMouseListener);
            overlayMouseListener = null;
        }
        requestInFlight.set(false);
        listenerRequestInFlight.set(false);
        trackRequestInFlight.set(false);
        discordRequestInFlight.set(false);
    }

    @Subscribe
    public void onChatMessage(ChatMessage event)
    {
        if (event == null)
        {
            return;
        }
        boolean simulated;
        synchronized (simulatedClanMessages)
        {
            simulated = event.getMessage() != null && simulatedClanMessages.remove(event.getMessage());
        }
        clanAchievementManager.onChatMessage(event);
        bossWeekManager.onChatMessage(event);
        processClanDiagnosticMessage(event.getType(), event.getMessage(), simulated);
    }

    @Subscribe
    public void onScreenshotTaken(ScreenshotTaken event)
    {
        clanAchievementManager.onScreenshotTaken(event);
    }

    private void processClanDiagnosticMessage(ChatMessageType type, String rawMessage, boolean simulated)
    {
        if (type != ChatMessageType.CLAN_MESSAGE || !config.rareDropDiagnosticsEnabled())
        {
            return;
        }

        String sanitized = MessageSanitizer.sanitize(rawMessage == null ? "" : rawMessage, type);
        if (sanitized.isEmpty() || sanitized.contains("</col>"))
        {
            return;
        }

        String message = Text.removeTags(sanitized).trim();
        if (message.isEmpty())
        {
            return;
        }

        ClanSystemMessageClassifier.SystemMessageType category =
            ClanSystemMessageClassifier.classify(rawMessage);
        if (category == ClanSystemMessageClassifier.SystemMessageType.NORMAL)
        {
            return;
        }

        String localPlayerName = client.getLocalPlayer() == null
            ? "" : client.getLocalPlayer().getName();
        String prefix = "";
        String diagnostic;
        if (category == ClanSystemMessageClassifier.SystemMessageType.DROP)
        {
            java.util.Optional<RareDropMessageParser.RareDrop> parsed =
                RareDropMessageParser.parseClanDrop(type, sanitized);
            if (parsed.isPresent())
            {
                RareDropMessageParser.RareDrop drop = parsed.get();
                boolean mine = !localPlayerName.isEmpty()
                    && normalizePlayerName(localPlayerName).equals(normalizePlayerName(drop.getPlayerName()));
                diagnostic = prefix + "DROP [" + (mine ? "YOUR DROP" : "OTHER PLAYER") + "] "
                    + drop.getPlayerName() + " | " + drop.getItemName()
                    + " | " + String.format(java.util.Locale.ROOT, "%,d", drop.getValue()) + " GP"
                    + " | " + drop.getSourceName();
                log.info("Clan rare drop detected: player={}, item={}, value={}, source={}, localPlayer={}, simulated={}",
                    drop.getPlayerName(), drop.getItemName(), drop.getValue(), drop.getSourceName(),
                    mine, simulated);
            }
            else
            {
                diagnostic = prefix + "DROP [PARSE FAILED] " + message;
                log.warn("Clan drop category detected but details could not be parsed: {}", message);
            }
        }
        else if (category == ClanSystemMessageClassifier.SystemMessageType.RAID_DROP
            || category == ClanSystemMessageClassifier.SystemMessageType.PET_DROP)
        {
            String marker;
            if (category == ClanSystemMessageClassifier.SystemMessageType.RAID_DROP)
            {
                marker = " received special loot from a raid:";
            }
            else if (message.contains(" received a pet:"))
            {
                marker = " received a pet:";
            }
            else if (message.contains(" has a pet:"))
            {
                marker = " has a pet:";
            }
            else
            {
                marker = " has a funny feeling like";
            }
            String playerName = extractPlayerName(message, marker);
            boolean mine = !playerName.isEmpty() && !localPlayerName.isEmpty()
                && normalizePlayerName(localPlayerName).equals(normalizePlayerName(playerName));
            String label = category == ClanSystemMessageClassifier.SystemMessageType.RAID_DROP
                ? "RAID DROP" : "PET DROP";
            String petName = category == ClanSystemMessageClassifier.SystemMessageType.PET_DROP
                ? extractDiagnosticPetName(message) : "";
            diagnostic = prefix + label + " [" + (mine ? "YOUR DROP" : "OTHER PLAYER") + "] "
                + (playerName.isEmpty() ? message : playerName
                    + (petName.isEmpty() ? " | " : " | " + petName + " | ") + message);
        }
        else
        {
            String label = category.name().replace('_', ' ');
            diagnostic = prefix + "CLAN EVENT [" + label + "] " + message;
            log.debug("Clan system event detected: category={}, message={}", category, message);
        }

        synchronized (rareDropDiagnostics)
        {
            rareDropDiagnostics.addFirst(toRuneLiteText(diagnostic));
            while (rareDropDiagnostics.size() > 10)
            {
                rareDropDiagnostics.removeLast();
            }
        }
    }

    private static String extractDiagnosticPetName(String message)
    {
        if (message == null)
        {
            return "";
        }
        String[] markers = { " being followed:", " received a pet:", " has a pet:" };
        for (String marker : markers)
        {
            int markerIndex = message.indexOf(marker);
            if (markerIndex >= 0)
            {
                int start = markerIndex + marker.length();
                int end = message.indexOf('.', start);
                String name = message.substring(start, end < 0 ? message.length() : end).trim();
                if (!name.isEmpty())
                {
                    return name;
                }
            }
        }
        return "";
    }

    private static String extractPlayerName(String message, String marker)
    {
        int markerIndex = message.indexOf(marker);
        return markerIndex <= 0 ? "" : message.substring(0, markerIndex).trim();
    }

    private void clearRareDropDiagnostics()
    {
        synchronized (rareDropDiagnostics)
        {
            rareDropDiagnostics.clear();
        }
    }

    private void runDiagnosticSimulation(int button)
    {
        if (!config.rareDropDiagnosticsEnabled())
        {
            return;
        }
        String localPlayerName = client.getLocalPlayer() == null
            ? "" : client.getLocalPlayer().getName();
        if (localPlayerName.isEmpty())
        {
            log.debug("Skipping Clan diagnostic simulation because the local player is unavailable.");
            return;
        }

        if (button == 0)
        {
            simulateDropMessages(localPlayerName, false);
        }
        else if (button == 1)
        {
            simulateRaidDropMessage(localPlayerName);
        }
        else if (button == 2)
        {
            simulatePetDropMessage(localPlayerName);
        }
        else if (button == 3)
        {
            simulateDropMessages("DebowyJacek", true);
        }
        else if (button == 4)
        {
            simulateCollectionLogMessage(localPlayerName);
        }
        else if (button == 6)
        {
            simulateBossWeekKillCountMessage();
        }
    }

    private void simulateBossWeekKillCountMessage()
    {
        String boss = BossWeekManager.BOSSES.get(secureRandom.nextInt(BossWeekManager.BOSSES.size()));
        String message = "Your " + boss + " kill count is: " + (++diagnosticBossKillCount) + ".";
        bossWeekManager.expectDiagnosticMessage();
        log.info("Generated synthetic Boss week KC message: {}", message);
        client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", message, "");
    }

    private void simulateCollectionLogMessage(String ignoredPlayerName)
    {
        String[] playerNames = {
            "Zezima", "30zl", "Hallowfell", "MadAngel", "DebowyJacek",
            "Lynx Titan", "B0aty", "Woox", "Settled", "J1mmy", "C Engineer",
            "Framed", "Manked", "SoloMission", "Gnomonkey"
        };
        String[] itemNames = {
            "Twisted bow", "Scythe of vitur", "Tumeken's shadow", "Elysian spirit shield",
            "Dragon warhammer", "Abyssal whip", "Third-age pickaxe", "Pet dark core",
            "Kree'arra", "Armadyl chestplate", "Bandos tassets", "Dragon claws",
            "Kodai insignia", "Eternal gem", "Bloodhound", "Heron", "Tangleroot",
            "Kalphite princess", "Mimic", "Giant squirrel", "Phoenix", "Chompy chick",
            "Fish sack", "Dagon'hai robes", "Saradomin hilt", "Zamorakian spear",
            "Onyx", "Enhanced crystal weapon seed", "Mutagen"
        };
        String playerName = playerNames[secureRandom.nextInt(playerNames.length)];
        String itemName = itemNames[secureRandom.nextInt(itemNames.length)];
        int totalEntries = 1530;
        int entryNumber = 1 + secureRandom.nextInt(totalEntries);
        String message = playerName + " received a new collection log item: "
            + itemName + " (" + entryNumber + "/" + totalEntries + ")";
        publishDiagnosticClanMessage(playerName, message);
    }

    private void simulateDropMessages(String playerName, boolean allTypes)
    {
        long value = 1L + secureRandom.nextInt(2_000_000_000);
        publishDiagnosticClanMessage(playerName,
            playerName + " received a drop: Hallowfell (" 
                + String.format(java.util.Locale.ROOT, "%,d", value) + " coins) from Mad Angel.");
        if (allTypes)
        {
            simulateRaidDropMessage(playerName);
            simulatePetDropMessage(playerName);
        }
    }

    private void simulateRaidDropMessage(String playerName)
    {
        long value = 1L + secureRandom.nextInt(2_000_000_000);
        publishDiagnosticClanMessage(playerName,
            playerName + " received special loot from a raid: Twisted bow ("
                + String.format(java.util.Locale.ROOT, "%,d", value) + " coins).");
    }

    // Collectible pets from OSRS Wiki (https://oldschool.runescape.wiki/w/Pet).
    // Only used by the developer diagnostic panel; each name is equally likely.
    private static final String[] DIAGNOSTIC_PETS = {
        "Abyssal orphan", "Aggy", "Baby Mole", "Baron",
        "Bran", "Beef", "Butch", "Callisto cub",
        "Dom", "Gull", "Hellpuppy", "Huberte",
        "Ikkle Hydra", "Jal-Nib-Rek", "Kalphite Princess", "Lil' Zik",
        "Lil'viathan", "Little Nightmare", "Maggot marquess", "Moxi",
        "Muphin", "Nexling", "Nid", "Noon",
        "Olmlet", "Pet chaos elemental", "Pet Dagannoth Prime", "Pet Dagannoth Rex",
        "Pet Dagannoth Supreme", "Pet dark core", "Pet General Graardor", "Pet K'ril Tsutsaroth",
        "Pet Kraken", "Pet Kree'arra", "Pet Smoke Devil", "Pet Snakeling",
        "Pet Zilyana", "Phoenix", "Prince Black Dragon", "Scorpia's offspring",
        "Scurry", "Skotos", "Smolcano", "Smol Heredit",
        "Sraracha", "Tiny tempor", "Tumeken's guardian", "TzRek-Jad",
        "Venenatis spiderling", "Vet'ion Jr.", "Vorki", "Wisp",
        "Yami", "Youngllef", "Baby chinchompa", "Beaver",
        "Giant Squirrel", "Heron", "Rift guardian", "Rock golem",
        "Rocky", "Soup", "Tangleroot", "Abyssal protector",
        "Bloodhound", "Chompy chick", "Herbi", "Lil' Creator",
        "Pet Penance Queen", "Quetzin", "Mr McGroot"
    };
    private int lastDiagnosticPetIndex = -1;
    private int diagnosticBossKillCount = 900_000_000 + (int) (System.currentTimeMillis() % 90_000_000L);

    private void simulatePetDropMessage(String playerName)
    {
        int index;
        if (lastDiagnosticPetIndex < 0)
        {
            index = secureRandom.nextInt(DIAGNOSTIC_PETS.length);
        }
        else
        {
            index = secureRandom.nextInt(DIAGNOSTIC_PETS.length - 1);
            if (index >= lastDiagnosticPetIndex) index++;
        }
        lastDiagnosticPetIndex = index;
        String petName = DIAGNOSTIC_PETS[index];
        // Preserve the original Clan Chat event path, including real achievement handling.
        publishDiagnosticClanMessage(playerName,
            playerName + " has a funny feeling like they're being followed: " + petName
                + (petName.endsWith(".") ? "" : "."));
    }

    private void publishDiagnosticClanMessage(String playerName, String message)
    {
        // Mark before adding the message: RuneLite may publish a ChatMessage event synchronously.
        synchronized (simulatedClanMessages)
        {
            simulatedClanMessages.add(message);
        }
        // Keep the diagnostic label local, but let the achievement manager
        // process this message exactly like a real Clan Chat system message.
        client.addChatMessage(ChatMessageType.CLAN_MESSAGE, playerName, message, playerName);
    }

    private List<String> getRareDropDiagnosticSnapshot()
    {
        synchronized (rareDropDiagnostics)
        {
            return new ArrayList<>(rareDropDiagnostics);
        }
    }

    private class RareDropDiagnosticOverlay extends Overlay
    {
        private final Rectangle[] testButtons = new Rectangle[7];

        private RareDropDiagnosticOverlay()
        {
            super(MennicaRadioPlugin.this);
            setPosition(OverlayPosition.TOP_LEFT);
            setLayer(OverlayLayer.ABOVE_WIDGETS);
            setMovable(true);
            setResizable(true);
            setPreferredSize(new Dimension(440, 450));
            setMinimumSize(300);
        }

        @Override
        public Dimension render(Graphics2D graphics)
        {
            if (!config.rareDropDiagnosticsEnabled())
            {
                return null;
            }

            List<String> entries = getRareDropDiagnosticSnapshot();
            Rectangle bounds = getBounds();
            int width = Math.max(300, bounds.width);
            int rowHeight = 40;
            int height = 180 + Math.max(1, entries.size()) * rowHeight + 8;
            Graphics2D g = (Graphics2D) graphics.create();
            g.setColor(new Color(18, 15, 12, 225));
            g.fillRoundRect(0, 0, width, height, 8, 8);
            g.setColor(new Color(190, 135, 65));
            g.drawRoundRect(0, 0, width - 1, height - 1, 8, 8);
            g.setFont(g.getFont().deriveFont(java.awt.Font.BOLD, 13F));
            g.setColor(new Color(255, 205, 125));
            g.drawString("MENNICA - CLAN DROP DIAGNOSTICS (LAST 10)", 10, 19);
            g.setFont(g.getFont().deriveFont(java.awt.Font.BOLD, 10F));
            String[] buttonLabels = {
                "TEST MY DROP", "TEST MY RAID DROP", "TEST MY PET", "TEST DEBOWYJACEK (ALL)",
                "COLLECTION LOG", "RESET PANEL", "TEST BOSS KC (+1)"
            };
            int buttonWidth = (width - 30) / 2;
            for (int i = 0; i < testButtons.length; i++)
            {
                int column = i % 2;
                int row = i / 2;
                Rectangle button = new Rectangle(10 + column * (buttonWidth + 10),
                    28 + row * 27, buttonWidth, 22);
                testButtons[i] = button;
                g.setColor(new Color(74, 49, 27));
                g.fillRoundRect(button.x, button.y, button.width, button.height, 6, 6);
                g.setColor(new Color(220, 165, 92));
                g.drawRoundRect(button.x, button.y, button.width, button.height, 6, 6);
                g.setColor(new Color(255, 225, 180));
                g.drawString(buttonLabels[i], button.x + 7, button.y + 15);
            }
            g.setFont(g.getFont().deriveFont(java.awt.Font.PLAIN, 11F));

            g.setColor(new Color(255, 205, 125));
            String status = "Boss KC: " + bossWeekManager.getDiagnostic();
            FontMetrics statusMetrics = g.getFontMetrics();
            int split = status.length();
            while (split > 0 && statusMetrics.stringWidth(status.substring(0, split)) > width - 20) split--;
            g.drawString(status.substring(0, split), 10, 151);
            if (split < status.length())
            {
                String rest = status.substring(split).trim();
                while (rest.length() > 3 && statusMetrics.stringWidth(rest + "...") > width - 20)
                    rest = rest.substring(0, rest.length() - 1);
                g.drawString(rest.length() < status.substring(split).trim().length() ? rest + "..." : rest, 10, 165);
            }

            if (entries.isEmpty())
            {
                g.setColor(Color.LIGHT_GRAY);
                g.drawString("Waiting for system Clan chat messages...", 10, 187);
            }
            else
            {
                int y = 187;
                for (String entry : entries)
                {
                    g.setColor(entry.contains("[YOUR DROP]")
                        ? new Color(120, 225, 145)
                        : entry.contains("[OTHER PLAYER]")
                            ? new Color(235, 205, 130)
                            : new Color(235, 145, 125));
                    String[] parts = entry.split(" \\| ", 4);
                    String firstLine = parts.length > 0 ? parts[0] : entry;
                    String secondLine = parts.length > 1
                        ? String.join(" | ", java.util.Arrays.copyOfRange(parts, 1, parts.length))
                        : "";
                    int maxWidth = width - 20;
                    FontMetrics metrics = g.getFontMetrics();
                    while (firstLine.length() > 3 && metrics.stringWidth(firstLine) > maxWidth)
                    {
                        firstLine = firstLine.substring(0, firstLine.length() - 4) + "...";
                    }
                    while (secondLine.length() > 3 && metrics.stringWidth(secondLine) > maxWidth)
                    {
                        secondLine = secondLine.substring(0, secondLine.length() - 4) + "...";
                    }
                    g.drawString(firstLine, 10, y);
                    if (!secondLine.isEmpty())
                    {
                        g.setColor(new Color(225, 225, 225));
                        g.drawString(secondLine, 10, y + 14);
                    }
                    y += rowHeight;
                }
            }
            g.dispose();
            return new Dimension(width, height);
        }

        private java.awt.Point toLocalPoint(java.awt.Point point)
        {
            if (point == null)
            {
                return null;
            }
            Rectangle bounds = getBounds();
            return new java.awt.Point(point.x - bounds.x, point.y - bounds.y);
        }

        private boolean isPointInside(java.awt.Point point)
        {
            if (!config.rareDropDiagnosticsEnabled() || point == null)
            {
                return false;
            }
            Rectangle bounds = getBounds();
            return bounds.contains(point);
        }

        private int getTestButtonAt(java.awt.Point point)
        {
            if (!config.rareDropDiagnosticsEnabled() || point == null)
            {
                return -1;
            }
            java.awt.Point local = toLocalPoint(point);
            for (int i = 0; i < testButtons.length; i++)
            {
                if (testButtons[i] != null && testButtons[i].contains(local))
                {
                    return i;
                }
            }
            return -1;
        }
    }

    private static String normalizePlayerName(String name)
    {
        return name == null
            ? ""
            : name.replace('_', ' ').trim().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
    }

    /** Apply settings changes and handle explicit connection/disconnection. */
    @Subscribe
    public void onConfigChanged(ConfigChanged event)
    {
        if (!"mennica-radio".equals(event.getGroup()))
        {
            return;
        }

        if ("clanAchievementsEnabled".equals(event.getKey()) || "dropShareButtonEnabled".equals(event.getKey()) || "achievementClanName".equals(event.getKey()))
        {
            clanAchievementManager.onPrivacySettingsChanged();
        }

        if ("skipCountEnabled".equals(event.getKey()))
        {
            updateTrackAnnouncementClanChat();
        }

        if ("enabled".equals(event.getKey()) && !config.enabled())
        {
            pairedBrowserActive = false;
        }

        if ("connectToWebsite".equals(event.getKey()))
        {
            if (config.connectToWebsite()) clientThread.invoke(this::startPairing);
            else { disconnectRadio(); clanAchievementManager.onPrivacySettingsChanged(); }
        }
    }

    /** Persist a token until the server confirms revocation; keep secrets out of logs. */
    private synchronized void queueRevocation(String token)
    {
        if (token == null || !token.matches("[A-Za-z0-9_-]{40,60}")) return;
        String old = config.revocationTokens();
        java.util.Set<String> tokens = new java.util.LinkedHashSet<>(java.util.Arrays.asList(old.split(",")));
        tokens.remove("");
        tokens.add(token);
        configManager.setConfiguration("mennica-radio","revocationTokens",String.join(",",tokens));
    }

    /** Invalidate local controls immediately and queue server-side token revocation. */
    private synchronized void disconnectRadio()
    {
        clanRosterSync.cancel();
        queueRevocation(pairingToken);
        queueRevocation(pendingPairToken);
        queueRevocation(config.pendingPairSecret());
        pairingToken = "";
        pendingPairCode = null;
        pendingPairToken = null;
        pairedBrowserActive = false;
        lastReportedNick = "";
        lastReportedToken = "";
        configManager.unsetConfiguration("mennica-radio","skipPairingToken");
        configManager.unsetConfiguration("mennica-radio","pendingPairSecret");
        // Clear local controls immediately; server revocation retries independently.
        if (running) notifyUser("Radio rozlaczone. Cofniecie tokena zostanie potwierdzone przez serwer.");
    }

    /** Retry the first queued token without requiring an active radio pairing. */
    private String lastRevocationToken;
    private long lastRevocationAttempt;
    private volatile int revocationFailures;

    private void pollRevocations()
    {
        if (!running || !revokeInFlight.compareAndSet(false,true)) return;
        String token = config.revocationTokens().split(",")[0];
        if (!token.matches("[A-Za-z0-9_-]{40,60}")) { revokeInFlight.set(false); return; }
        final long now = System.nanoTime();
        if (!token.equals(lastRevocationToken)) revocationFailures = 0;
        else if (revocationFailures > 0 && now - lastRevocationAttempt <
            TimeUnit.SECONDS.toNanos(Math.min(300L, 5L << Math.min(6, revocationFailures)))) {
            revokeInFlight.set(false); return;
        }
        lastRevocationToken = token;
        lastRevocationAttempt = now;
        JsonObject body = new JsonObject();
        body.addProperty("token",token);
        Request request = MennicaNetwork.request(this).url(MennicaNetwork.BASE+"/api/radio/plugin/pair/revoke")
            .post(RequestBody.create(MediaType.parse("application/json"),gson.toJson(body))).build();
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override public void onFailure(Call call,IOException exception) { revocationFailures = Math.min(6, revocationFailures + 1); revokeInFlight.set(false); }
            @Override public void onResponse(Call call,Response response) throws IOException
            {
                try (Response closeable=response)
                {
                    if (closeable.isSuccessful())
                    {
                        revocationFailures = 0;
                        synchronized (MennicaRadioPlugin.this)
                        {
                            java.util.Set<String> tokens = new java.util.LinkedHashSet<>(java.util.Arrays.asList(config.revocationTokens().split(",")));
                            tokens.remove(token);
                            tokens.remove("");
                            configManager.setConfiguration("mennica-radio","revocationTokens",String.join(",",tokens));
                        }
                    }
                    else revocationFailures = Math.min(6, revocationFailures + 1);
                }
                finally { revokeInFlight.set(false); }
            }
        });
    }

    private void pairingFailed(String token, String message)
    {
        synchronized (this)
        {
            if (token != null && !token.equals(pendingPairToken)) return;
            disconnectRadio();
            configManager.setConfiguration("mennica-radio","connectToWebsite",false);
        }
        notifyUser(message);
    }

    @Subscribe
    public void onGameTick(net.runelite.api.events.GameTick event)
    {
        updateRadioPlayerNick();
        clanRosterSync.tick(pairingToken);
        ensureRosterSyncButton();
    }

    @Subscribe
    public void onGameStateChanged(net.runelite.api.events.GameStateChanged event)
    {
        clanRosterSync.onState(event.getGameState());
    }

    private net.runelite.api.widgets.Widget rosterSyncButton;
    private net.runelite.api.widgets.Widget rosterSyncParent;

    private void ensureRosterSyncButton()
    {
        net.runelite.api.widgets.Widget parent = client.getWidget(693, 2);
        if (parent == null || parent.isHidden()) { rosterSyncParent = null; rosterSyncButton = null; return; }
        if (parent == rosterSyncParent && rosterSyncButton != null && parent.getChild(rosterSyncButton.getIndex()) == rosterSyncButton) return;
        rosterSyncParent = parent;
        rosterSyncButton = parent.createChild(-1, net.runelite.api.widgets.WidgetType.TEXT);
        rosterSyncButton.setOriginalWidth(54).setOriginalHeight(18).setOriginalX(82).setXPositionMode(net.runelite.api.widgets.WidgetPositionMode.ABSOLUTE_RIGHT).setOriginalY(8);
        rosterSyncButton.setText("SYNC").setTextColor(0xff981f).setFontId(495).setTextShadowed(true);
        rosterSyncButton.setAction(0, "Synchronizuj klan");
        rosterSyncButton.setHasListener(true);
        rosterSyncButton.setOnOpListener((net.runelite.api.widgets.JavaScriptCallback) event -> clanRosterSync.requestSync(pairingToken));
        rosterSyncButton.revalidate();
    }

    private void updateRadioPlayerNick()
    {
        if(client.getGameState()!=net.runelite.api.GameState.LOGGED_IN||client.getLocalPlayer()==null)return;
        String nick=client.getLocalPlayer().getName();
        if(nick==null)return;
        nick=nick.replace('\u00a0',' ').trim();
        if(nick.matches("[A-Za-z0-9 _-]{1,12}"))radioPlayerNick=nick;
    }

    /** Generate a fresh random code and token and open the browser confirmation page. */
    private synchronized void startPairing()
    {
        if (!running || !config.connectToWebsite() || !pairingToken.isEmpty()) return;
        updateRadioPlayerNick();
        if(client.getGameState()!=net.runelite.api.GameState.LOGGED_IN||client.getLocalPlayer()==null||radioPlayerNick.isEmpty())
        {
            pairingFailed(null,"Zaloguj sie do gry przed parowaniem radia.");
            return;
        }
        if (pendingPairCode != null || !pairRequestInFlight.compareAndSet(false, true))
        {
            return;
        }
        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://") || base.length() > 200)
        {
            pairRequestInFlight.set(false);
            pairingFailed(null,"Set https://miednica.site as the website URL in plugin settings first.");
            return;
        }
        final String serverBase = base;

        byte[] codeBytes = new byte[32];
        byte[] tokenBytes = new byte[32];
        secureRandom.nextBytes(codeBytes);
        secureRandom.nextBytes(tokenBytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(codeBytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes);

        JsonObject body = new JsonObject();
        body.addProperty("code", code);
        body.addProperty("tokenHash", sha256Hex(token));
        body.addProperty("nick", radioPlayerNick);
        pendingPairToken = token;
        configManager.setConfiguration("mennica-radio","pendingPairSecret",token);
        Request request = MennicaNetwork.request(this)
            .url(base + "/api/radio/plugin/pair/start")
            .header("Accept", "application/json")
            .post(RequestBody.create(MediaType.parse("application/json"), gson.toJson(body)))
            .build();

        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                pairRequestInFlight.set(false);
                log.warn("Could not start RuneLite pairing", exception);
                pairingFailed(token,"Could not start website pairing. Check the server URL.");
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!running || !config.connectToWebsite() || !token.equals(pendingPairToken)) return;
                    if (!closeable.isSuccessful())
                    {
                        pairingFailed(token,"Could not start website pairing. HTTP " + closeable.code());
                        return;
                    }
                    synchronized (MennicaRadioPlugin.this) {
                        if (!running || !config.connectToWebsite() || !token.equals(pendingPairToken)) return;
                        pendingPairStartedAt = System.currentTimeMillis();
                        pendingPairCode = code;
                    }
                    String pairUrl = serverBase + "/?mennicaPair=" + code;
                    // Open the pairing URL immediately from the HTTP callback.
                    // Do not queue this behind another async task: the pairing code is
                    // already expiring on the server while the user waits for the page.
                    try
                    {
                        LinkBrowser.browse(pairUrl);
                        notifyUser("Otwarto strone Mennicy. Potwierdz polaczenie.");
                    }
                    catch (Exception exception)
                    {
                        log.warn("Could not open Mennica website for pairing", exception);
                        notifyUser("Open the Mennica website to finish pairing: " + pairUrl);
                    }
                }
                finally
                {
                    pairRequestInFlight.set(false);
                }
            }
        });
    }

    /** Wait for confirmation of the exact pending request; persist only the matching token. */
    private String lastPendingPairToken;
    private long lastPendingPairAttemptNanos;
    private volatile int pairStatusFailures;

    private void pollPairingStatus()
    {
        String code = pendingPairCode;
        final String expectedToken = pendingPairToken;
        if (!running || !config.connectToWebsite() || code == null || expectedToken == null || pairStatusInFlight.get())
        {
            return;
        }
        if (System.currentTimeMillis() - pendingPairStartedAt > 300000L)
        {
            pairingFailed(expectedToken,"Website pairing expired. Try connecting again.");
            return;
        }
        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://"))
        {
            return;
        }
        final long now = System.nanoTime();
        final long age = System.currentTimeMillis() - pendingPairStartedAt;
        if (!expectedToken.equals(lastPendingPairToken)) pairStatusFailures = 0;
        final int failures = pairStatusFailures;
        final long interval = TimeUnit.SECONDS.toNanos(Math.max(age < 20000L ? 2 : age < 60000L ? 5 : 10, failures == 0 ? 0 : 5L << Math.min(3, failures - 1)));
        if (expectedToken.equals(lastPendingPairToken) && now - lastPendingPairAttemptNanos < interval) return;
        HttpUrl url = HttpUrl.parse(base + "/api/radio/plugin/pair/status");
        if (url == null || !pairStatusInFlight.compareAndSet(false, true))
        {
            return;
        }
        lastPendingPairToken = expectedToken;
        lastPendingPairAttemptNanos = now;
        url = url.newBuilder().addQueryParameter("codeHash", sha256Hex(code)).build();
        Request request = MennicaNetwork.request(this).url(url).header("Accept", "application/json").get().build();
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                if (expectedToken.equals(pendingPairToken)) pairStatusFailures = Math.min(4, pairStatusFailures + 1);
                pairStatusInFlight.set(false);
                log.debug("RuneLite pairing status request failed", exception);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!running || !config.connectToWebsite() || !code.equals(pendingPairCode) || !expectedToken.equals(pendingPairToken)) return;
                    if (closeable.code() == 410)
                    {
                        pairingFailed(expectedToken,"Website pairing expired. Try connecting again.");
                        return;
                    }
                    if (!closeable.isSuccessful() || closeable.body() == null)
                    {
                        pairStatusFailures = Math.min(4, pairStatusFailures + 1);
                        return;
                    }
                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    pairStatusFailures = 0;
                    if (payload != null && payload.has("confirmed") && payload.get("confirmed").getAsBoolean())
                    {
                        synchronized (MennicaRadioPlugin.this)
                        {
                            if (!running || !config.connectToWebsite() || !code.equals(pendingPairCode) || !expectedToken.equals(pendingPairToken)) return;
                            pairingToken = expectedToken;
                            configManager.setConfiguration("mennica-radio", "skipPairingToken", expectedToken);
                            configManager.unsetConfiguration("mennica-radio","pendingPairSecret");
                            pendingPairCode = null;
                            pendingPairToken = null;
                            notifyUser("RuneLite polaczony ze strona Mennicy.");
                        }
                    }
                }
                catch (RuntimeException exception)
                {
                    if (expectedToken.equals(pendingPairToken)) pairStatusFailures = Math.min(4, pairStatusFailures + 1);
                    log.debug("Invalid RuneLite pairing response", exception);
                }
                finally
                {
                    pairStatusInFlight.set(false);
                }
            }
        });
    }

    /** Refresh paired listener state and publish a changed game nickname. */

    // R7: keep the original demand and adaptive cadence; align active reads.
    // Unknown or unavailable backends fall back for the session, without repeated probes.
    private boolean privateSessionHealthy(String token, String nick, long now)
    {
        if (!"https://miednica.site".equals(MennicaNetwork.serverBase(config.serverUrl()))) return false;
        if (!notificationSocket.sessionReady()) return false;
        JsonObject status = notificationSocket.takeSessionStatus(token);
        if (status != null) applyBrowserStatus(status, token, "");
        if (!token.equals(pairingToken) || !config.connectToWebsite()) return false;
        if (notificationSocket.sessionNeedsRefresh(token, now)) notificationSocket.requestSession(token, now);
        return notificationSocket.sessionHealthy(token, now)
            && (nick.isEmpty() || (nick.equals(lastReportedNick) && token.equals(lastReportedToken)));
    }

    private boolean realtimeTrackHealthy(long now)
    {
        if (!currentTrackNeeded() || !"https://miednica.site".equals(MennicaNetwork.serverBase(config.serverUrl()))) return false;
        final JsonObject track = notificationSocket.takeTrackState();
        if (track != null)
        {
            try { applyCurrentTrack(track); }
            catch (RuntimeException e) { log.debug("Invalid realtime track state", e); return false; }
        }
        notificationSocket.requestTrack(now);
        return notificationSocket.trackHealthy(now);
    }

    private boolean realtimeSkipHealthy(String token, String video, long started, long generation, long now)
    {
        if (!skipStatusEligible() || skipRequestInFlight.get() || !token.equals(pairingToken)
            || !"https://miednica.site".equals(MennicaNetwork.serverBase(config.serverUrl()))
            || !notificationSocket.sessionHealthy(token, now)) return false;
        final String key = video + ":" + started;
        final JsonObject status = notificationSocket.takeSkipState(key, generation);
        if (status != null)
        {
            try { applySkipStatus(status, token, key, generation); }
            catch (RuntimeException e) { log.debug("Invalid realtime SKIP state", e); return false; }
        }
        notificationSocket.requestSkip(video, started, generation, now);
        return notificationSocket.skipHealthy(key, generation, now);
    }

    private void pollRadioSnapshot()
    {
        if (snapshotInFlight.get()) return;
        if (snapshotLegacy || !running || !config.connectToWebsite() || pairingToken == null || pairingToken.isEmpty())
        {
            if (snapshotFallbackReset)
            {
                snapshotFallbackReset = false;
                lastTrackRequestNanos = RadioTrackPolling.NEVER;
                browserStatusCadence.reset();
                skipStatusCadence.reset();
            }
            pollPairedBrowserStatus();
            pollCurrentTrackIfEnabled();
            pollSkipStatusIfEnabled();
            return;
        }
        // Never overlap legacy callbacks during a transition from unpaired mode.
        if (browserStatusInFlight.get() || trackRequestInFlight.get() || skipStatusInFlight.get()) return;
        final String token = pairingToken;
        final String nick = radioPlayerNick;
        final long now = System.nanoTime();
        final boolean privateHealthy = privateSessionHealthy(token, nick, now);
        if (!token.equals(pairingToken)) return;
        final boolean realtimeTrack = realtimeTrackHealthy(now);
        final boolean trackReplyPending = "https://miednica.site".equals(MennicaNetwork.serverBase(config.serverUrl())) && notificationSocket.trackReplyPending(now);
        final String video = currentVideoId;
        final long started = currentTrackStartedAt;
        final String key = video + ":" + started;
        final long generation = skipVoteGeneration.get();
        final boolean trackWanted = currentTrackNeeded();
        if (!trackWanted)
        {
            lastTrackRequestNanos = RadioTrackPolling.NEVER;
            clearCurrentTrack(false);
        }
        final boolean skipWanted = skipStatusEligible();
        if (!skipWanted) pollSkipStatusIfEnabled();
        final boolean fast = RadioPollingDemand.fastPairingStatus(pairedBrowserActive, trackWanted, !currentVideoId.isEmpty());
        final boolean sessionReplyPending = "https://miednica.site".equals(MennicaNetwork.serverBase(config.serverUrl())) && notificationSocket.sessionReplyPending(token, now);
        final boolean statusDue = !privateHealthy && !sessionReplyPending && browserStatusCadence.isDue(now, token, nick, fast);
        final boolean trackDue = !realtimeTrack && !trackReplyPending && trackWanted && RadioTrackPolling.isDue(now, lastTrackRequestNanos, observedEmptyQueue);
        final boolean realtimeSkip = skipWanted && realtimeSkipHealthy(token, video, started, generation, now);
        final boolean skipReplyPending = "https://miednica.site".equals(MennicaNetwork.serverBase(config.serverUrl())) && notificationSocket.skipReplyPending(key, generation, now);
        final boolean skipDue = !realtimeSkip && !skipReplyPending && skipWanted && !skipRequestInFlight.get() && skipStatusCadence.isDue(now, token, key);
        if (!statusDue && !trackDue && !skipDue) return;
        final int failures = snapshotFailures;
        if (failures > 0 && now - snapshotFailureAt < TimeUnit.SECONDS.toNanos(15L << (failures - 1))) return;
        // Coalesce eligible status and track reads, including idle 15-second cadence.
        final boolean status = statusDue || (!privateHealthy && !sessionReplyPending && RadioPollingDemand.coalesceStatus(fast, observedEmptyQueue, trackDue, skipDue));
        final boolean track = trackDue || (!realtimeTrack && !trackReplyPending && trackWanted && RadioPollingDemand.coalesceTrack(fast, observedEmptyQueue, statusDue, skipDue));
        final boolean skip = !realtimeSkip && !skipReplyPending && skipWanted && !skipRequestInFlight.get() && (skipDue || (fast && (statusDue || trackDue)));
        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://") || base.length() > 200 || !token.equals(pairingToken)) return;
        if (!snapshotInFlight.compareAndSet(false, true)) return;
        JsonObject body = new JsonObject();
        body.addProperty("token", token);
        body.addProperty("status", status);
        body.addProperty("track", track);
        body.addProperty("skip", skip);
        if (status && !nick.isEmpty() && (!nick.equals(lastReportedNick) || !token.equals(lastReportedToken)))
            body.addProperty("nick", nick);
        if (skip)
        {
            body.addProperty("videoId", video);
            body.addProperty("startedAt", started);
            skipStatusCadence.attempted(now, token, key);
        }
        if (status) browserStatusCadence.attempted(now, token, nick, fast);
        if (track) lastTrackRequestNanos = now;
        Request req = MennicaNetwork.request(this)
            .url(base + "/api/radio/plugin/snapshot")
            .header("Accept", "application/json")
            .post(RequestBody.create(MediaType.parse("application/json"), gson.toJson(body))).build();
        serviceHttp.newCall(req).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                if (running && token.equals(pairingToken))
                {
                    if (status) pairedBrowserActive = false;
                    snapshotFailureAt = System.nanoTime();
                    snapshotFailures = Math.min(4, snapshotFailures + 1);
                }
                snapshotInFlight.set(false);
            }
            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!running || !config.connectToWebsite() || !token.equals(pairingToken)) return;
                    if (closeable.code() == 404 || closeable.code() == 405 || closeable.code() == 501)
                    {
                        snapshotFallbackReset = true;
                        snapshotLegacy = true;
                        return;
                    }
                    if (!closeable.isSuccessful() || closeable.body() == null)
                        throw new IllegalStateException("Snapshot unavailable");
                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    if (payload == null || !payload.has("version") || payload.get("version").getAsInt() != 1
                        || (status && (!payload.has("status") || !payload.get("status").isJsonObject()))
                        || (track && (!payload.has("track") || !payload.get("track").isJsonObject()))
                        || (skip && (!payload.has("skip") || !payload.get("skip").isJsonObject())))
                        throw new IllegalStateException("Invalid snapshot");
                    if (status) applyBrowserStatus(payload.getAsJsonObject("status"), token, nick);
                    if (!running || !config.connectToWebsite() || !token.equals(pairingToken)) return;
                    if (track) applyCurrentTrack(payload.getAsJsonObject("track"));
                    if (skip) applySkipStatus(payload.getAsJsonObject("skip"), token, key, generation);
                    snapshotFailures = 0;
                }
                catch (RuntimeException exception)
                {
                    if (running && token.equals(pairingToken))
                    {
                        if (status) pairedBrowserActive = false;
                        snapshotFailureAt = System.nanoTime();
                        snapshotFailures = Math.min(4, snapshotFailures + 1);
                    }
                    log.debug("MENNICA Radio snapshot unavailable, retrying with backoff", exception);
                }
                finally
                {
                    snapshotInFlight.set(false);
                }
            }
        });
    }

    private void applyBrowserStatus(JsonObject payload, String requestedToken, String requestedNick)
    {
        if (!running) return;
        if (!config.connectToWebsite() || !requestedToken.equals(pairingToken)) return;
        if (payload != null && payload.has("paired") && !payload.get("paired").getAsBoolean()) {
            synchronized (MennicaRadioPlugin.this) {
                if (requestedToken.equals(pairingToken)) { disconnectRadio(); configManager.setConfiguration("mennica-radio","connectToWebsite",false); }
            }
            return;
        }
        if (payload != null && payload.has("paired") && payload.get("paired").getAsBoolean()
            && !requestedNick.isEmpty() && requestedToken.equals(pairingToken) && config.connectToWebsite())
        {
            lastReportedNick = requestedNick;
            lastReportedToken = requestedToken;
        }
        pairedBrowserActive = config.enabled() && payload != null
            && payload.has("paired") && payload.get("paired").getAsBoolean()
            && payload.has("active") && payload.get("active").getAsBoolean();
    }

    private void applySkipStatus(JsonObject payload, String requestedToken, String requestedTrackKey, long voteGeneration)
    {
        if (!running || !config.enabled()) return;
        if (payload == null || !skipStatusEligible() || !requestedToken.equals(pairingToken)
            || !requestedTrackKey.equals(currentVideoId + ":" + currentTrackStartedAt)
            || voteGeneration != skipVoteGeneration.get() || skipRequestInFlight.get()) return;
        if (!payload.has("active") || !payload.get("active").getAsBoolean())
        {
            boolean hadSkipCount = currentSkipVotes != 0 || currentSkipListeners != 0;
            currentSkipVotes = 0;
            currentSkipListeners = 0;
            currentTrackSkipVoted = false;
            if (hadSkipCount) updateTrackAnnouncementClanChat();
            return;
        }
        int votes = payload.has("votes") ? payload.get("votes").getAsInt() : 0;
        int listeners = payload.has("listeners") ? payload.get("listeners").getAsInt() : 0;
        boolean voted = payload.has("voted") && payload.get("voted").getAsBoolean();
        boolean changed = votes != currentSkipVotes || listeners != currentSkipListeners;
        currentSkipVotes = votes;
        currentSkipListeners = listeners;
        currentTrackSkipVoted = voted;
        if (changed) updateTrackAnnouncementClanChat();
    }

    private void applyCurrentTrack(JsonObject payload)
    {
        if (!currentTrackNeeded()) return;
        if (payload == null)
        {
            return;
        }
        if (!payload.has("videoId") || payload.get("videoId").isJsonNull()
            || !payload.has("title") || payload.get("title").isJsonNull())
        {
            clearCurrentTrack(true);
            return;
        }

        String videoId = payload.get("videoId").getAsString();
        String title = toRuneLiteText(payload.get("title").getAsString());
        String trackKey = videoId + ":" + (payload.has("startedAt") ? payload.get("startedAt").getAsString() : "");

        if (videoId.isEmpty() || title.isEmpty())
        {
            clearCurrentTrack(true);
            return;
        }

        currentTrackTitle = title;
        currentVideoId = videoId;
        currentTrackStartedAt = payload.has("startedAt") ? payload.get("startedAt").getAsLong() : 0L;
        currentTrackDuration = payload.has("duration") && !payload.get("duration").isJsonNull()
            ? payload.get("duration").getAsDouble() : 0D;
        currentTrackPosition = payload.has("currentTime") && !payload.get("currentTime").isJsonNull()
            ? payload.get("currentTime").getAsDouble() : 0D;
        currentTrackPlaying = payload.has("playing") && payload.get("playing").getAsBoolean();
        currentTrackProgressUpdatedAt = payload.has("progressUpdatedAt") && !payload.get("progressUpdatedAt").isJsonNull()
            ? payload.get("progressUpdatedAt").getAsLong() : 0L;

        if (!trackKey.equals(skipStatusTrackKey))
        {
            skipStatusTrackKey = trackKey;
            currentSkipVotes = 0;
            currentSkipListeners = 0;
            currentTrackSkipVoted = false;
        }

        if (lastTrackKey == null)
        {
            // Announce the first song added after an observed empty queue.
            boolean announceFirstAfterEmptyQueue = true;
            observedEmptyQueue = false;
            lastTrackKey = trackKey;
            if (announceFirstAfterEmptyQueue)
            {
                trackOverlayVisibleUntil = System.currentTimeMillis() + 8000L;
                if (config.trackTitleAnnouncementsEnabled() && config.clanChatEnabled())
                {
                    String chatMessage = "Aktualnie gramy: " + title;
                    if (config.enabled() && config.skipCountEnabled()
                        && (currentSkipListeners > 0 || currentSkipVotes > 0))
                    {
                        chatMessage += " [Skip " + currentSkipVotes + "/" + currentSkipListeners + "]";
                    }
                    final String announcement = chatMessage;
                    clientThread.invoke(() -> {
                        if (!currentTrackNeeded() || !config.trackTitleAnnouncementsEnabled()
                            || !config.clanChatEnabled() || !trackKey.equals(lastTrackKey)) return;
                        trackAnnouncementClanMessage = client.addChatMessage(
                            ChatMessageType.CLAN_MESSAGE, "", announcement, "");
                    });
                }
            }
            return;
        }

        if (!trackKey.equals(lastTrackKey))
        {
            boolean firstTrackRead = lastTrackKey == null;
            lastTrackKey = trackKey;
            if (!firstTrackRead)
            {
                trackOverlayVisibleUntil = System.currentTimeMillis() + 8000L;
                trackAnnouncementClanMessage = null;
                if (config.trackTitleAnnouncementsEnabled() && config.clanChatEnabled())
                {
                    String chatMessage = "Aktualnie gramy: " + title;
                    if (config.enabled() && config.skipCountEnabled()
                        && (currentSkipListeners > 0 || currentSkipVotes > 0))
                    {
                        chatMessage += " [Skip " + currentSkipVotes + "/" + currentSkipListeners + "]";
                    }
                    final String announcement = chatMessage;
                    clientThread.invoke(() -> {
                        if (!currentTrackNeeded() || !config.trackTitleAnnouncementsEnabled()
                            || !config.clanChatEnabled() || !trackKey.equals(lastTrackKey)) return;
                        trackAnnouncementClanMessage = client.addChatMessage(
                            ChatMessageType.CLAN_MESSAGE, "", announcement, "");
                    });
                }
            }
        }
    }

    private volatile int legacyStatusFailures;
    private volatile long legacyStatusFailureAt;
    private String legacyStatusToken;

    private void pollPairedBrowserStatus()
    {
        final String requestedToken = pairingToken;
        if (!running || !config.connectToWebsite() || requestedToken == null || requestedToken.isEmpty())
        {
            pairedBrowserActive = false;
            browserStatusCadence.reset();
            legacyStatusFailures = 0;
            legacyStatusToken = null;
            return;
        }
        final String requestedNick = radioPlayerNick;
        final boolean fast = RadioPollingDemand.fastPairingStatus(pairedBrowserActive, currentTrackNeeded(), !currentVideoId.isEmpty());
        final long now = System.nanoTime();
        if (privateSessionHealthy(requestedToken, requestedNick, now)) return;
        if (!requestedToken.equals(pairingToken)) return;
        if (!requestedToken.equals(legacyStatusToken)) { legacyStatusToken = requestedToken; legacyStatusFailures = 0; }
        final int failures = legacyStatusFailures;
        if (failures > 0 && now - legacyStatusFailureAt < TimeUnit.SECONDS.toNanos(15L << (failures - 1))) return;
        if (!browserStatusCadence.isDue(now, requestedToken, requestedNick, fast)
            || !browserStatusInFlight.compareAndSet(false, true))
        {
            return;
        }
        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://") || base.length() > 200)
        {
            pairedBrowserActive = false;
            browserStatusCadence.reset();
            browserStatusInFlight.set(false);
            return;
        }
        if (!running || !config.connectToWebsite() || !requestedToken.equals(pairingToken))
        {
            browserStatusCadence.reset();
            browserStatusInFlight.set(false);
            return;
        }
        browserStatusCadence.attempted(now, requestedToken, requestedNick, fast);
        JsonObject body = new JsonObject();
        body.addProperty("token", requestedToken);
        if (!requestedNick.isEmpty() && (!requestedNick.equals(lastReportedNick) || !requestedToken.equals(lastReportedToken)))
        {
            body.addProperty("nick", requestedNick);
        }
        Request request = MennicaNetwork.request(this)
            .url(base + "/api/radio/plugin/status")
            .header("Accept", "application/json")
            .post(RequestBody.create(MediaType.parse("application/json"), gson.toJson(body)))
            .build();
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                if (requestedToken.equals(pairingToken)) { pairedBrowserActive = false; legacyStatusFailureAt = System.nanoTime(); legacyStatusFailures = Math.min(4, legacyStatusFailures + 1); }
                browserStatusInFlight.set(false);
                log.debug("MENNICA Radio paired browser status request failed", exception);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!running || !config.connectToWebsite() || !requestedToken.equals(pairingToken)) return;
                    if (!closeable.isSuccessful() || closeable.body() == null)
                    {
                        pairedBrowserActive = false;
                        legacyStatusFailureAt = System.nanoTime();
                        legacyStatusFailures = Math.min(4, legacyStatusFailures + 1);
                        return;
                    }
                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    applyBrowserStatus(payload, requestedToken, requestedNick);
                    legacyStatusFailures = 0;
                }
                catch (RuntimeException exception)
                {
                    if (requestedToken.equals(pairingToken)) { pairedBrowserActive = false; legacyStatusFailureAt = System.nanoTime(); legacyStatusFailures = Math.min(4, legacyStatusFailures + 1); }
                    log.debug("Invalid MENNICA Radio paired browser status response", exception);
                }
                finally
                {
                    browserStatusInFlight.set(false);
                }
            }
        });
    }

    /** Submit a user-triggered vote for the current video and playback instance. */
    private void submitSkipVote()
    {
        if (!running || !config.enabled() || !config.connectToWebsite() || pairingToken == null || pairingToken.isEmpty() || !pairedBrowserActive || !config.trackOverlaySkipEnabled())
        {
            return;
        }
        if (currentVideoId == null || currentVideoId.isEmpty() || currentTrackStartedAt <= 0L
            || !skipRequestInFlight.compareAndSet(false, true))
        {
            return;
        }
        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://"))
        {
            skipRequestInFlight.set(false);
            notifyUser("Invalid Mennica website URL.");
            return;
        }
        skipVoteGeneration.incrementAndGet();
        JsonObject body = new JsonObject();
        body.addProperty("token", pairingToken);
        body.addProperty("videoId", currentVideoId);
        body.addProperty("startedAt", currentTrackStartedAt);
        Request request = MennicaNetwork.request(this)
            .url(base + "/api/radio/plugin/skip")
            .header("Accept", "application/json")
            .post(RequestBody.create(MediaType.parse("application/json"), gson.toJson(body)))
            .build();
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                skipRequestInFlight.set(false);
                notifyUser("SKIP vote could not be sent. Check the website connection.");
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!running || !config.enabled()) return;
                    if (closeable.body() == null)
                    {
                        notifyUser("SKIP vote failed. HTTP " + closeable.code());
                        return;
                    }
                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    if (!closeable.isSuccessful())
                    {
                        String error = payload != null && payload.has("error")
                            ? toRuneLiteText(payload.get("error").getAsString())
                            : "SKIP vote failed. HTTP " + closeable.code();
                        notifyUser(error);
                        return;
                    }
                    if (payload != null)
                    {
                        int votes = payload.has("votes") ? payload.get("votes").getAsInt() : 0;
                        int listeners = payload.has("listeners") ? payload.get("listeners").getAsInt() : 0;
                        boolean skipped = payload.has("skipped") && payload.get("skipped").getAsBoolean();
                        currentSkipVotes = votes;
                        currentSkipListeners = listeners;
                        currentTrackSkipVoted = true;
                        updateTrackAnnouncementClanChat();
                        if (skipped) notifyUser("All listeners voted. Skipping track.");
                    }
                }
                catch (RuntimeException exception)
                {
                    log.debug("Invalid RuneLite SKIP response", exception);
                }
                finally
                {
                    skipRequestInFlight.set(false);
                }
            }
        });
    }

    private void notifyUser(String message)
    {
        String safe = toRuneLiteText(message);
        if (!safe.isEmpty())
        {
            clientThread.invoke(() -> client.addChatMessage(ChatMessageType.CONSOLE, "", safe, null));
        }
    }

    private static String sha256Hex(String value)
    {
        try
        {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest)
            {
                result.append(String.format("%02x", item & 0xff));
            }
            return result.toString();
        }
        catch (Exception exception)
        {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private class TrackOverlay extends Overlay
    {
        private Rectangle skipButton = new Rectangle();
        private TrackOverlay()
        {
            super(MennicaRadioPlugin.this);
            setPosition(OverlayPosition.ABOVE_CHATBOX_RIGHT);
            setLayer(OverlayLayer.ABOVE_WIDGETS);
            setMovable(true);
            setResizable(true);
            setPreferredSize(new Dimension(320, 42));
            setMinimumSize(42);
        }
        @Override
        public Dimension render(Graphics2D graphics)
        {
            String title = currentTrackTitle;
            boolean showTitle = config.trackTitleAnnouncementsEnabled() && title != null && !title.isEmpty();
            boolean showSkip = config.trackOverlaySkipEnabled() && !currentTrackSkipVoted
                && !currentVideoId.isEmpty() && currentTrackStartedAt > 0L;
            boolean showSkipCount = config.skipCountEnabled()
                && (currentSkipVotes > 0 || currentSkipListeners > 0);
            Rectangle bounds = getBounds();
            int width = Math.max(220, bounds.width);
            int height = Math.max(42, bounds.height);
            if (!pairedBrowserActive)
            {
                // Keep the reserved overlay size, but do not display a pairing prompt.
                skipButton = new Rectangle();
                return new Dimension(width, height);
            }
            if (!showTitle && !showSkip && !showSkipCount)
            {
                skipButton = new Rectangle();
                return null;
            }
            int padding = 2;
            int gap = 4;
            float fontSize = getConfiguredTitleFontSize();
            Graphics2D g = (Graphics2D) graphics.create();
            String label = "SKIP";
            float buttonFontSize = 12F;
            g.setFont(graphics.getFont().deriveFont(buttonFontSize));
            FontMetrics buttonMetrics = g.getFontMetrics();
            int buttonWidth = buttonMetrics.stringWidth(label) + 10;
            int buttonHeight = Math.max(18, Math.min(height - padding * 2, buttonMetrics.getHeight() + 6));
            String skipCountText = currentSkipVotes + "/" + currentSkipListeners;
            g.setFont(graphics.getFont().deriveFont(buttonFontSize));
            FontMetrics countMetrics = g.getFontMetrics();
            int countWidth = showSkipCount ? countMetrics.stringWidth(skipCountText) : 0;
            int countGap = showSkipCount && (showSkip || showTitle) ? gap : 0;
            int titleMaxWidth = Math.max(0, width - padding * 2
                - (showSkip ? buttonWidth + (showTitle ? gap : 0) : 0)
                - (showSkipCount ? countWidth + countGap + (showSkip ? gap : 0) : 0));
            int textWidth = 0;
            if (showTitle)
            {
                g.setFont(getConfiguredFont(graphics.getFont().getStyle(), fontSize));
                FontMetrics titleMetrics = g.getFontMetrics();
                String fittedTitle = fitTitle(title, titleMetrics, titleMaxWidth);
                int textY = (height - titleMetrics.getHeight()) / 2 + titleMetrics.getAscent();
                textWidth = titleMetrics.stringWidth(fittedTitle);
                g.setColor(new Color(225, 225, 225));
                g.drawString(fittedTitle, padding, textY);
                if (config.trackProgressOverlayEnabled())
                {
                    float progress = RadioPlaybackProgress.fraction(currentTrackDuration,
                        currentTrackPosition, currentTrackPlaying, currentTrackProgressUpdatedAt,
                        System.currentTimeMillis());
                    int filledWidth = Math.round(textWidth * progress);
                    if (filledWidth > 0)
                    {
                        Graphics2D progressGraphics = (Graphics2D) g.create();
                        progressGraphics.clipRect(padding, 0, filledWidth, height);
                        progressGraphics.setPaint(getConfiguredProgressPaint(padding, padding + filledWidth));
                        progressGraphics.drawString(fittedTitle, padding, textY);
                        progressGraphics.dispose();
                    }
                }
            }
            if (showSkip)
            {
                int buttonX = padding + (showTitle ? textWidth + (textWidth > 0 ? gap : 0) : 0);
                int buttonY = (height - buttonHeight) / 2;
                boolean enabled = pairingToken != null && !pairingToken.isEmpty();
                g.setColor(enabled ? new Color(255, 255, 255, 42) : new Color(120, 120, 120, 25));
                g.fillRoundRect(buttonX, buttonY, buttonWidth, buttonHeight, 5, 5);
                g.setFont(graphics.getFont().deriveFont(buttonFontSize));
                buttonMetrics = g.getFontMetrics();
                g.setColor(enabled ? Color.WHITE : new Color(190, 190, 190));
                g.drawString(label, buttonX + (buttonWidth - buttonMetrics.stringWidth(label)) / 2,
                    (height - buttonMetrics.getHeight()) / 2 + buttonMetrics.getAscent());
                skipButton = new Rectangle(bounds.x + buttonX, bounds.y + buttonY, buttonWidth, buttonHeight);
            }
            else
            {
                skipButton = new Rectangle();
            }
            if (showSkipCount)
            {
                int countX = padding + (showTitle ? textWidth + (textWidth > 0 ? gap : 0) : 0)
                    + (showSkip ? buttonWidth + gap : 0);
                g.setFont(graphics.getFont().deriveFont(buttonFontSize));
                g.setColor(new Color(220, 220, 220));
                g.drawString(skipCountText, countX,
                    (height - countMetrics.getHeight()) / 2 + countMetrics.getAscent());
            }
            g.dispose();
            return new Dimension(width, height);
        }
        private float getConfiguredTitleFontSize()
        {
            switch (config.trackOverlayFontSize())
            {
                case Malenka: return 12F;
                case Wienksza: return 14F;
                case Niedurza: return 16F;
                case Durza:
                default: return 18F;
            }
        }

        private java.awt.Font getConfiguredFont(int style, float size)
        {
            switch (config.trackOverlayFontFamily())
            {
                case RuneScape:
                    return FontManager.getRunescapeFont().deriveFont(style, size);
                case Serif:
                    return new java.awt.Font(java.awt.Font.SERIF, style, 12).deriveFont(size);
                case Monospaced:
                    return new java.awt.Font(java.awt.Font.MONOSPACED, style, 12).deriveFont(size);
                case Dialog:
                    return new java.awt.Font(java.awt.Font.DIALOG_INPUT, style, 12).deriveFont(size);
                case SansSerif:
                default:
                    return new java.awt.Font(java.awt.Font.SANS_SERIF, style, 12).deriveFont(size);
            }
        }

        private Paint getConfiguredProgressPaint(int startX, int endX)
        {
            switch (config.trackOverlayProgressColor())
            {
                case Zolty:
                    return new Color(255, 220, 70);
                case Niebieski:
                    return new Color(90, 170, 255);
                case Kolorowy:
                    int width = Math.max(2, endX - startX);
                    return new LinearGradientPaint(
                        startX, 0, startX + width, 0,
                        new float[] { 0F, 0.17F, 0.34F, 0.51F, 0.68F, 0.85F, 1F },
                        new Color[] {
                            new Color(255, 65, 65),
                            new Color(255, 165, 45),
                            new Color(255, 235, 65),
                            new Color(65, 210, 105),
                            new Color(65, 150, 255),
                            new Color(145, 85, 235),
                            new Color(235, 75, 185)
                        },
                        CycleMethod.NO_CYCLE);
                case Zielony:
                default:
                    return new Color(105, 220, 175);
            }
        }
        private String fitTitle(String value, FontMetrics metrics, int maxWidth)
        {
            if (maxWidth <= 0) return "";
            if (metrics.stringWidth(value) <= maxWidth) return value;
            String ellipsis = "...";
            int end = value.length();
            while (end > 0 && metrics.stringWidth(value.substring(0, end) + ellipsis) > maxWidth) end--;
            return end > 0 ? value.substring(0, end) + ellipsis : "";
        }
        private boolean isSkipButtonAt(java.awt.Point point)
        {
            return pairedBrowserActive && config.trackOverlaySkipEnabled() && !currentTrackSkipVoted
                && pairingToken != null && !pairingToken.isEmpty() && skipButton.contains(point);
        }
    }

    /** Demand for the three event streams is independent of track and pairing. */
    private boolean radioEventsNeeded()
    {
        return running && config.enabled() && RadioPollingDemand.radioEvents(
            config.publicChatEnabled(), config.privateChatEnabled(), config.clanChatEnabled());
    }

    private boolean listenerEventsNeeded()
    {
        return running && config.enabled() && config.listenerCountAnnouncementsEnabled()
            && RadioPollingDemand.privateOrClan(config.privateChatEnabled(), config.clanChatEnabled());
    }

    private boolean discordEventsNeeded()
    {
        return running && config.enabled() && config.discordAnnouncementsEnabled()
            && RadioPollingDemand.privateOrClan(config.privateChatEnabled(), config.clanChatEnabled());
    }

    private boolean radioTrafficActive()
    {
        return pairedBrowserActive || !currentVideoId.isEmpty();
    }

    /** One request for selected public feeds; legacy transport is a session-local fallback. */
    private void pollNotificationFeeds()
    {
        if (!running) return;
        int mask = 0;
        if (radioEventsNeeded()) mask |= 1; else { lastEventId = -1L; radioEventPolling.reset(); }
        if (listenerEventsNeeded()) mask |= 2; else { lastListenerEventId = -1L; listenerEventPolling.reset(); }
        if (discordEventsNeeded()) mask |= 4; else { lastDiscordEventId = -1L; discordEventPolling.reset(); }
        if (mask != combinedDemandMask)
        {
            combinedDemandMask = mask;
            combinedRadioPolling.reset();
            combinedDiscordPolling.reset();
            notificationSocket.invalidate();
        }
        final boolean privateSessionDemand = running && config.connectToWebsite() && pairingToken != null && !pairingToken.isEmpty();
        final boolean auxiliaryDemand = client.getGameState() == net.runelite.api.GameState.LOGGED_IN
            && (config.partyFinderEnabled() || config.announcementBoardEnabled());
        final String auxiliaryBase = MennicaNetwork.serverBase(config.serverUrl());
        // Party Finder and coffer use the production Mennica API; never send their
        // socket credentials to a configurable third-party host.
        final boolean auxiliarySocket = (auxiliaryDemand || privateSessionDemand) && "https://miednica.site".equals(auxiliaryBase);
        if (auxiliarySocket) notificationSocket.tick(serviceHttp, auxiliaryBase, System.nanoTime());
        if (mask == 0) { if (!auxiliarySocket) notificationSocket.stop(); return; }
        if (combinedEventsInFlight.get()) return;
        if (legacyEventTransport)
        {
            if (!auxiliarySocket) notificationSocket.stop();
            pollIfEnabled();
            pollListenerCountIfEnabled();
            pollDiscordAnnouncementsIfEnabled();
            return;
        }
        final RadioEventPolling cadence = (mask & 3) != 0 ? combinedRadioPolling : combinedDiscordPolling;
        final long now = System.nanoTime();
        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://") || base.length() > 200) { notificationSocket.stop(); return; }
        // Do not probe a native socket on old deployments lacking the R5b batch.
        if (notificationBatchSupported) notificationSocket.tick(serviceHttp, base, now);
        final int failures = notificationFailures;
        if (failures > 0 && now - notificationFailureAt < TimeUnit.SECONDS.toNanos(15L << (failures - 1))) return;
        final boolean pushed = notificationSocket.ready();
        if (pushed ? !notificationSocket.isDue(now, cadence.intervalSeconds(now, radioTrafficActive()) == 5)
                   : !cadence.isDue(now, radioTrafficActive())) return;
        HttpUrl url = HttpUrl.parse(base + "/api/radio/plugin/events-batch");
        if (url == null || !combinedEventsInFlight.compareAndSet(false,true)) return;
        final int requestedMask = mask;
        final long radioAfter = lastEventId, listenerAfter = lastListenerEventId, discordAfter = lastDiscordEventId;
        HttpUrl.Builder query = url.newBuilder();
        if ((mask & 1) != 0) query.addQueryParameter("radio", Long.toString(radioAfter));
        if ((mask & 2) != 0) query.addQueryParameter("listeners", Long.toString(listenerAfter));
        if ((mask & 4) != 0) query.addQueryParameter("discord", Long.toString(discordAfter));
        Request request = MennicaNetwork.request(this).url(query.build()).header("Accept","application/json").get().build();
        cadence.attempted(now);
        if (pushed) notificationSocket.attempted(now);
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override public void onFailure(Call call, IOException exception)
            {
                if (running) notificationFailed();
                log.debug("Notification batch network failure; retrying with backoff", exception);
                combinedEventsInFlight.set(false);
            }
            @Override public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!running) return;
                    if (!closeable.isSuccessful() || closeable.body() == null)
                    {
                        if (closeable.code() == 404 || closeable.code() == 405 || closeable.code() == 501)
                            legacyEventTransport = true;
                        else notificationFailed();
                        return;
                    }
                    JsonObject payload = gson.fromJson(closeable.body().string(), JsonObject.class);
                    JsonObject streams = RadioEventBatch.validate(payload, requestedMask, radioAfter, listenerAfter, discordAfter);
                    notificationBatchSupported = true;
                    int n = 0;
                    if ((requestedMask & 1) != 0 && radioEventsNeeded() && lastEventId == radioAfter)
                        n = Math.max(n, consumeRadioEvents(streams.getAsJsonObject("radio")));
                    if ((requestedMask & 2) != 0 && listenerEventsNeeded() && lastListenerEventId == listenerAfter)
                        n = Math.max(n, consumeListenerEvents(streams.getAsJsonObject("listeners")));
                    if ((requestedMask & 4) != 0 && discordEventsNeeded() && lastDiscordEventId == discordAfter)
                        n = Math.max(n, consumeDiscordEvents(streams.getAsJsonObject("discord")));
                    cadence.received(System.nanoTime(), n);
                    notificationFailures = 0;
                }
                catch (RuntimeException | IOException exception)
                {
                    if (running) notificationFailed();
                    log.debug("Notification batch response failed; retrying with backoff", exception);
                }
                finally { combinedEventsInFlight.set(false); }
            }
        });
    }

    private int consumeRadioEvents(JsonObject payload)
    {
        if (payload == null || !payload.has("events") || !payload.get("events").isJsonArray())
        {
            return 0;
        }

        if (lastEventId < 0 && payload.has("cursor"))
        {
            lastEventId = payload.get("cursor").getAsLong();
            return 0;
        }

        JsonArray events = payload.getAsJsonArray("events");
        final long before = lastEventId;
        for (JsonElement element : events)
        {
            if (!element.isJsonObject())
            {
                continue;
            }
            JsonObject event = element.getAsJsonObject();
            if (!event.has("id") || !event.has("message"))
            {
                continue;
            }
            long id = event.get("id").getAsLong();
            String message = event.get("message").getAsString();
            if (id <= lastEventId || message.trim().isEmpty() || message.length() > 160)
            {
                continue;
            }

            lastEventId = id;
            String chatMessage = toRuneLiteText(message);
            if (chatMessage.isEmpty())
            {
                continue;
            }

            clientThread.invoke(() -> {
                if (!radioEventsNeeded()) return;
                // Route announcements only to the chat tabs selected in the plugin configuration.
                if (config.publicChatEnabled())
                {
                    client.addChatMessage(ChatMessageType.PUBLICCHAT, CHAT_SENDER, chatMessage, null);
                }
                if (config.privateChatEnabled() && !isFirstListenerAnnouncement(chatMessage))
                {
                    client.addChatMessage(ChatMessageType.PRIVATECHAT, CHAT_SENDER, chatMessage, null);
                }
                if (config.clanChatEnabled())
                {
                    client.addChatMessage(ChatMessageType.CLAN_MESSAGE, "", chatMessage, "");
                }
            });
        }
        return lastEventId > before ? events.size() : 0;
    }

    private int consumeListenerEvents(JsonObject payload)
    {
        if (payload == null || !payload.has("events") || !payload.get("events").isJsonArray())
        {
            return 0;
        }

        if (lastListenerEventId < 0 && payload.has("cursor"))
        {
            lastListenerEventId = payload.get("cursor").getAsLong();
            return 0;
        }

        JsonArray events = payload.getAsJsonArray("events");
        final long before = lastListenerEventId;
        for (JsonElement element : events)
        {
            if (!element.isJsonObject())
            {
                continue;
            }
            JsonObject event = element.getAsJsonObject();
            if (!event.has("id") || !event.has("message"))
            {
                continue;
            }

            long id = event.get("id").getAsLong();
            String message = event.get("message").getAsString();
            if (id <= lastListenerEventId)
            {
                continue;
            }
            lastListenerEventId = id;

            String chatMessage = toRuneLiteText(message);
            if (!chatMessage.isEmpty())
            {
                // The first listener gets a short Clan message and a longer private invite.
                if (isFirstListenerAnnouncement(chatMessage))
                {
                    clientThread.invoke(() -> {
                        if (!listenerEventsNeeded()) return;
                        if (config.privateChatEnabled())
                        {
                            client.addChatMessage(ChatMessageType.PRIVATECHAT, CHAT_SENDER, FIRST_LISTENER_MESSAGE, null);
                        }
                        if (config.clanChatEnabled())
                        {
                            client.addChatMessage(ChatMessageType.CLAN_MESSAGE, "", "Ktos rozkreca imprezke na Miednicy!", "");
                        }
                    });
                }
                else
                {
                    clientThread.invoke(() -> {
                        if (listenerEventsNeeded() && config.clanChatEnabled())
                            client.addChatMessage(ChatMessageType.CLAN_MESSAGE, "", chatMessage, "");
                    });
                }
            }
        }
        return lastListenerEventId > before ? events.size() : 0;
    }

    private int consumeDiscordEvents(JsonObject payload)
    {
        if (payload == null || !payload.has("events") || !payload.get("events").isJsonArray())
        {
            return 0;
        }

        if (lastDiscordEventId < 0 && payload.has("cursor"))
        {
            lastDiscordEventId = payload.get("cursor").getAsLong();
            return 0;
        }

        JsonArray events = payload.getAsJsonArray("events");
        final long before = lastDiscordEventId;
        for (JsonElement element : events)
        {
            if (!element.isJsonObject())
            {
                continue;
            }
            JsonObject event = element.getAsJsonObject();
            if (!event.has("id"))
            {
                continue;
            }

            long id = event.get("id").getAsLong();
            if (id <= lastDiscordEventId)
            {
                continue;
            }
            lastDiscordEventId = id;

            String chatMessage = "W dziale ogloszenia pojawil sie nowy post! #miednica";
            clientThread.invoke(() -> {
                if (!discordEventsNeeded()) return;
                if (config.privateChatEnabled())
                {
                    client.addChatMessage(ChatMessageType.PRIVATECHAT, CHAT_SENDER, chatMessage, null);
                }
                if (config.clanChatEnabled())
                {
                    client.addChatMessage(ChatMessageType.CLAN_MESSAGE, "", chatMessage, "");
                }
            });
        }
        return lastDiscordEventId > before ? events.size() : 0;
    }

    /** Consume new radio announcements using the event cursor. */
    private void pollIfEnabled()
    {
        if (!radioEventsNeeded())
        {
            lastEventId = -1L;
            radioEventPolling.reset();
            return;
        }
        final long now = System.nanoTime();
        if (requestInFlight.get() || !radioEventPolling.isDue(now, radioTrafficActive())) return;

        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://") || base.length() > 200)
        {
            return;
        }

        HttpUrl url = HttpUrl.parse(base + "/api/radio/plugin/events");
        if (url == null)
        {
            return;
        }
        url = url.newBuilder().addQueryParameter("after", Long.toString(lastEventId)).build();

        Request request = MennicaNetwork.request(this)
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build();

        if (!requestInFlight.compareAndSet(false, true))
        {
            return;
        }

        radioEventPolling.attempted(now);
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                requestInFlight.set(false);
                log.debug("MENNICA Radio request failed", exception);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!radioEventsNeeded()) return;
                    if (!closeable.isSuccessful() || closeable.body() == null)
                    {
                        return;
                    }

                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    radioEventPolling.received(System.nanoTime(), consumeRadioEvents(payload));
                }
                catch (RuntimeException exception)
                {
                    log.debug("Invalid MENNICA Radio response", exception);
                }
                finally
                {
                    requestInFlight.set(false);
                }
            }
        });
    }

    /** Consume listener changes independently of the track feed. */
    private void pollListenerCountIfEnabled()
    {
        if (!listenerEventsNeeded())
        {
            // Start from the current server cursor when the option is enabled again.
            lastListenerEventId = -1L;
            listenerEventPolling.reset();
            return;
        }
        final long now = System.nanoTime();
        if (listenerRequestInFlight.get() || !listenerEventPolling.isDue(now, radioTrafficActive())) return;

        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://") || base.length() > 200)
        {
            return;
        }

        HttpUrl url = HttpUrl.parse(base + "/api/radio/plugin/listener-events");
        if (url == null)
        {
            return;
        }
        url = url.newBuilder()
            .addQueryParameter("after", Long.toString(lastListenerEventId))
            .build();

        Request request = MennicaNetwork.request(this)
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build();

        if (!listenerRequestInFlight.compareAndSet(false, true))
        {
            return;
        }

        listenerEventPolling.attempted(now);
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                listenerRequestInFlight.set(false);
                log.debug("MENNICA Radio listener-count request failed", exception);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!listenerEventsNeeded()) return;
                    if (!closeable.isSuccessful() || closeable.body() == null)
                    {
                        return;
                    }

                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    listenerEventPolling.received(System.nanoTime(), consumeListenerEvents(payload));
                }
                catch (RuntimeException exception)
                {
                    log.debug("Invalid MENNICA Radio listener-count response", exception);
                }
                finally
                {
                    listenerRequestInFlight.set(false);
                }
            }
        });
    }

    /** Consume Discord announcement events and add local notifications. */
    private void pollDiscordAnnouncementsIfEnabled()
    {
        if (!discordEventsNeeded())
        {
            lastDiscordEventId = -1L;
            discordEventPolling.reset();
            return;
        }
        final long now = System.nanoTime();
        if (discordRequestInFlight.get() || !discordEventPolling.isDue(now, radioTrafficActive())) return;

        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://") || base.length() > 200)
        {
            return;
        }

        HttpUrl url = HttpUrl.parse(base + "/api/radio/plugin/discord-events");
        if (url == null)
        {
            return;
        }
        url = url.newBuilder()
            .addQueryParameter("after", Long.toString(lastDiscordEventId))
            .build();

        Request request = MennicaNetwork.request(this)
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build();

        if (!discordRequestInFlight.compareAndSet(false, true))
        {
            return;
        }

        discordEventPolling.attempted(now);
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                discordRequestInFlight.set(false);
                log.debug("MENNICA Radio Discord announcement request failed", exception);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!discordEventsNeeded()) return;
                    if (!closeable.isSuccessful() || closeable.body() == null)
                    {
                        return;
                    }

                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    discordEventPolling.received(System.nanoTime(), consumeDiscordEvents(payload));
                }
                catch (RuntimeException exception)
                {
                    log.debug("Invalid MENNICA Radio Discord announcement response", exception);
                }
                finally
                {
                    discordRequestInFlight.set(false);
                }
            }
        });
    }

    /** Read vote counts for the current paired playback instance. */
    private boolean skipStatusEligible()
    {
        return running && config.enabled() && config.connectToWebsite()
            && pairingToken != null && !pairingToken.isEmpty()
            && currentVideoId != null && !currentVideoId.isEmpty() && currentTrackStartedAt > 0L
            && RadioSkipStatusCadence.needed(pairedBrowserActive, config.trackOverlaySkipEnabled(), config.skipCountEnabled());
    }

    private void pollSkipStatusIfEnabled()
    {
        if (!skipStatusEligible())
        {
            skipStatusCadence.reset();
            boolean hadSkipCount = currentSkipVotes != 0 || currentSkipListeners != 0;
            currentSkipVotes = 0;
            currentSkipListeners = 0;
            currentTrackSkipVoted = false;
            if (hadSkipCount) updateTrackAnnouncementClanChat();
            return;
        }
        final String requestedToken = pairingToken;
        final String requestedVideoId = currentVideoId;
        final long requestedStartedAt = currentTrackStartedAt;
        final String requestedTrackKey = requestedVideoId + ":" + requestedStartedAt;
        final long voteGeneration = skipVoteGeneration.get();
        final long now = System.nanoTime();
        if (skipRequestInFlight.get() || realtimeSkipHealthy(requestedToken, requestedVideoId, requestedStartedAt, voteGeneration, now) || !skipStatusCadence.isDue(now, requestedToken, requestedTrackKey)
            || !skipStatusInFlight.compareAndSet(false, true))
        {
            return;
        }
        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://") || base.length() > 200)
        {
            skipStatusInFlight.set(false);
            return;
        }
        if (!skipStatusEligible() || !requestedToken.equals(pairingToken)
            || !requestedTrackKey.equals(currentVideoId + ":" + currentTrackStartedAt)
            || skipRequestInFlight.get() || voteGeneration != skipVoteGeneration.get())
        {
            skipStatusCadence.reset();
            skipStatusInFlight.set(false);
            return;
        }
        skipStatusCadence.attempted(now, requestedToken, requestedTrackKey);
        JsonObject body = new JsonObject();
        body.addProperty("token", requestedToken);
        body.addProperty("videoId", requestedVideoId);
        body.addProperty("startedAt", requestedStartedAt);
        Request request = MennicaNetwork.request(this)
            .url(base + "/api/radio/plugin/skip-status")
            .header("Accept", "application/json")
            .post(RequestBody.create(MediaType.parse("application/json"), gson.toJson(body)))
            .build();
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                skipStatusInFlight.set(false);
                log.debug("MENNICA Radio SKIP status request failed", exception);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!running || !config.enabled()) return;
                    if (!closeable.isSuccessful() || closeable.body() == null) return;
                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    applySkipStatus(payload, requestedToken, requestedTrackKey, voteGeneration);
                }
                catch (RuntimeException exception)
                {
                    log.debug("Invalid MENNICA Radio SKIP status response", exception);
                }
                finally
                {
                    skipStatusInFlight.set(false);
                }
            }
        });
    }

    /** Update only the stored local track-announcement message node. */
    private void updateTrackAnnouncementClanChat()
    {
        clientThread.invoke(() -> {
            if (trackAnnouncementClanMessage == null || !config.clanChatEnabled() || !config.trackTitleAnnouncementsEnabled())
            {
                return;
            }

            String message = "Aktualnie gramy: " + currentTrackTitle;
            if (config.enabled() && config.skipCountEnabled()
                && (currentSkipListeners > 0 || currentSkipVotes > 0))
            {
                message += " [Skip " + currentSkipVotes + "/" + currentSkipListeners + "]";
            }

            trackAnnouncementClanMessage.setValue(message);
            trackAnnouncementClanMessage.setRuneLiteFormatMessage(null);
            client.refreshChat();
        });
    }
    private boolean currentTrackNeeded()
    {
        return running && config.enabled() && RadioPollingDemand.currentTrack(
            config.trackTitleAnnouncementsEnabled(), config.clanChatEnabled(),
            config.connectToWebsite() && pairingToken != null && !pairingToken.isEmpty() && pairedBrowserActive,
            config.trackOverlaySkipEnabled(), config.skipCountEnabled());
    }

    /** Both absent and blank tracks invalidate the complete local playback instance. */
    private void clearCurrentTrack(boolean empty)
    {
        lastTrackKey = null;
        observedEmptyQueue = empty;
        currentTrackTitle = "";
        currentVideoId = "";
        currentTrackStartedAt = 0L;
        currentTrackDuration = 0D;
        currentTrackPosition = 0D;
        currentTrackPlaying = false;
        currentTrackProgressUpdatedAt = 0L;
        trackOverlayVisibleUntil = 0L;
        trackAnnouncementClanMessage = null;
        currentSkipVotes = 0;
        currentSkipListeners = 0;
        currentTrackSkipVoted = false;
        skipStatusTrackKey = null;
    }

    /** Refresh title, timing and overlay state; announce track transitions. */
    private void pollCurrentTrackIfEnabled()
    {
        if (!currentTrackNeeded())
        {
            lastTrackRequestNanos = RadioTrackPolling.NEVER;
            clearCurrentTrack(false);
            return;
        }
        final long now = System.nanoTime();
        if (trackRequestInFlight.get() || realtimeTrackHealthy(now) || !RadioTrackPolling.isDue(now, lastTrackRequestNanos, observedEmptyQueue))
        {
            return;
        }

        String base = MennicaNetwork.serverBase(config.serverUrl());
        if (!base.startsWith("https://") || base.length() > 200)
        {
            return;
        }

        HttpUrl url = HttpUrl.parse(base + "/api/radio/plugin/current-track");
        if (url == null || !trackRequestInFlight.compareAndSet(false, true))
        {
            return;
        }
        lastTrackRequestNanos = now;

        Request request = MennicaNetwork.request(this)
            .url(url)
            .header("Accept", "application/json")
            .get()
            .build();

        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                trackRequestInFlight.set(false);
                log.debug("MENNICA Radio current-track request failed", exception);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!currentTrackNeeded()) return;
                    if (!closeable.isSuccessful() || closeable.body() == null)
                    {
                        return;
                    }

                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    applyCurrentTrack(payload);
                }
                catch (RuntimeException exception)
                {
                    log.debug("Invalid MENNICA Radio current-track response", exception);
                }
                finally
                {
                    trackRequestInFlight.set(false);
                }
            }
        });
    }

    @Subscribe
    public void onMenuEntryAdded(MenuEntryAdded event)
    {
        int groupId = WidgetUtil.componentToInterface(event.getActionParam1());
        int childId = WidgetUtil.componentToId(event.getActionParam1());

        // In the split private-message interface, keep only the MENNICA website action.
        if (groupId == InterfaceID.PM_CHAT
            && CHAT_SENDER.equals(Text.removeTags(event.getTarget())))
        {
            if ("Report".equals(event.getOption()))
            {
                client.createMenuEntry(1)
                    .setOption(OPEN_WEBSITE_OPTION)
                    .setTarget("")
                    .setType(MenuAction.RUNELITE)
                    .onClick(entry -> CompletableFuture.runAsync(this::openWebsite));
            }

            return;
        }

        // Keep the existing context-menu behavior for announcements in the main chatbox.
        if (!"Report".equals(event.getOption())
            || groupId != InterfaceID.CHATBOX
            || !CHAT_SENDER.equals(Text.removeTags(event.getTarget())))
        {
            return;
        }

        Widget senderWidget = client.getWidget(InterfaceID.CHATBOX, childId);
        if (senderWidget == null || senderWidget.getParent() == null
            || senderWidget.getParent().getId() != InterfaceID.Chatbox.SCROLLAREA)
        {
            return;
        }

        int firstLine = WidgetUtil.componentToId(InterfaceID.Chatbox.LINE0);
        int messageChildId = (childId - firstLine) * 4 + 1;
        Widget messageWidget = senderWidget.getParent().getChild(messageChildId);
        if (messageWidget == null || messageWidget.getText() == null
            || messageWidget.getText().trim().isEmpty())
        {
            return;
        }

        client.createMenuEntry(1)
            .setOption(OPEN_WEBSITE_OPTION)
            .setTarget("")
            .setType(MenuAction.RUNELITE)
            .onClick(entry -> CompletableFuture.runAsync(this::openWebsite));
    }

    @Subscribe
    public void onMenuOpened(MenuOpened event)
    {
        MenuEntry[] entries = event.getMenuEntries();
        if (entries == null)
        {
            return;
        }

        for (MenuEntry entry : entries)
        {
            if (entry == null || !CHAT_SENDER.equals(Text.removeTags(entry.getTarget())))
            {
                continue;
            }

            int groupId = WidgetUtil.componentToInterface(entry.getParam1());
            int childId = WidgetUtil.componentToId(entry.getParam1());
            if (groupId == InterfaceID.PM_CHAT && isFirstListenerPrivateMessage(groupId, childId))
            {
                client.createMenuEntry(-1)
                    .setOption(FIRST_LISTENER_WEBSITE_OPTION)
                    .setTarget("")
                    .setType(MenuAction.RUNELITE)
                    .onClick(menuEntry -> CompletableFuture.runAsync(this::openWebsite));
                // Keep native Report and other menu entries available.
                return;
            }
        }
    }

    private boolean isFirstListenerPrivateMessage(int groupId, int childId)
    {
        Widget senderWidget = client.getWidget(groupId, childId);
        if (senderWidget == null)
        {
            return false;
        }
        if (FIRST_LISTENER_MESSAGE.equals(Text.removeTags(senderWidget.getText())))
        {
            return true;
        }

        Widget parent = senderWidget.getParent();
        if (parent == null || parent.getChildren() == null)
        {
            return false;
        }
        for (Widget child : parent.getChildren())
        {
            if (child != null && FIRST_LISTENER_MESSAGE.equals(Text.removeTags(child.getText())))
            {
                return true;
            }
        }
        return false;
    }

    private void openWebsite()
    {
        try
        {
            LinkBrowser.browse(WEBSITE_URL);
        }
        catch (Exception exception)
        {
            log.warn("Could not open the MENNICA website", exception);
        }
    }

    private static boolean isFirstListenerAnnouncement(String message)
    {
        return message != null && message.startsWith("Ktos rozkreca imprezke na Miednicy");
    }

    private static String toRuneLiteText(String message)
    {
        String ascii = message
            .replace("\u0141", "L")
            .replace("\u0142", "l");
        ascii = Normalizer.normalize(ascii, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "");
        // RuneLite's chat font does not reliably support emoji or other non-ASCII glyphs.
        return ascii.replaceAll("[^\\x20-\\x7E]", "").replace("<", "").replace(">", "").trim();
    }

    @Provides
    MennicaRadioConfig provideConfig(ConfigManager configManager)
    {
        return configManager.getConfig(MennicaRadioConfig.class);
    }
}
