package com.mennica.radio;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.Locale;
import java.util.Optional;
import javax.imageio.ImageIO;
import javax.inject.Inject;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.events.ChatMessage;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.ScreenshotTaken;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.util.ImageCapture;
import net.runelite.client.util.Text;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Clan achievement event transport and owner-only screenshot sharing.
 * The manager is started/stopped by MennicaRadioPlugin and receives its
 * ChatMessage and ScreenshotTaken events through explicit delegation.
 */
final class ClanAchievementManager
{
    private static final Logger log = LoggerFactory.getLogger(ClanAchievementManager.class);
    private static final MediaType JSON = MediaType.parse("application/json");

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
    @Inject private ImageCapture imageCapture;

    private final Deque<PendingDrop> pendingDrops = new ArrayDeque<>();
    private volatile boolean running;
    private DropShareOverlay overlay;
    private MouseAdapter mouseListener;

    @Inject
    private ClanAchievementManager()
    {
    }

    void startUp()
    {
        serviceHttp = MennicaNetwork.client(httpClient);
        running = true;
        overlay = new DropShareOverlay();
        overlayManager.add(overlay);
        mouseListener = new MouseAdapter()
        {
            private boolean pressed;

            @Override
            public MouseEvent mousePressed(MouseEvent event)
            {
                if (overlay != null && overlay.isShareButtonAtCanvasPoint(event.getPoint()))
                {
                    pressed = true;
                    event.consume();
                }
                return event;
            }

            @Override
            public MouseEvent mouseReleased(MouseEvent event)
            {
                if (pressed)
                {
                    pressed = false;
                    event.consume();
                    if (event.getButton() == MouseEvent.BUTTON1 && overlay != null
                        && overlay.isShareButtonAtCanvasPoint(event.getPoint()))
                    {
                        clientThread.invoke(ClanAchievementManager.this::captureNextDrop);
                    }
                }
                return event;
            }

            @Override
            public MouseEvent mouseClicked(MouseEvent event)
            {
                if (overlay != null && overlay.isShareButtonAtCanvasPoint(event.getPoint()))
                {
                    event.consume();
                }
                return event;
            }
        };
        mouseManager.registerMouseListener(mouseListener);
    }

    void shutDown()
    {
        running = false;
        MennicaNetwork.cancelCalls(httpClient, this);
        if (overlay != null)
        {
            overlayManager.remove(overlay);
            overlay = null;
        }
        if (mouseListener != null)
        {
            mouseManager.unregisterMouseListener(mouseListener);
            mouseListener = null;
        }
        synchronized (pendingDrops)
        {
            pendingDrops.clear();
        }
    }

    /** Clear pending sharing state when relevant consent is withdrawn. */
    void onPrivacySettingsChanged()
    {
        if (!config.connectToWebsite() || !config.clanAchievementsEnabled() || !config.dropShareButtonEnabled())
        {
            synchronized (pendingDrops) { pendingDrops.clear(); }
            MennicaNetwork.cancelCalls(httpClient, this);
        }
    }

    /** Gate the selected clan and consent, classify the system event and send the parsed payload. */
    void onChatMessage(ChatMessage event)
    {
        if (!running || !config.clanAchievementsEnabled() || event == null || event.getType() != ChatMessageType.CLAN_MESSAGE)
        {
            return;
        }
        if (!config.connectToWebsite() || normalizeName(config.achievementClanName()).isEmpty() || client.getClanChannel() == null
            || !normalizeName(config.achievementClanName()).equals(normalizeName(client.getClanChannel().getName()))) return;
        String token = configManager.getConfiguration("mennica-radio", "skipPairingToken");
        if (token == null || token.isEmpty())
        {
            return;
        }
        String rawMessage = event.getMessage();
        if (rawMessage == null || rawMessage.isEmpty())
        {
            return;
        }

        ClanSystemMessageClassifier.SystemMessageType category =
            ClanSystemMessageClassifier.classify(rawMessage);
        if (category != ClanSystemMessageClassifier.SystemMessageType.DROP
            && category != ClanSystemMessageClassifier.SystemMessageType.RAID_DROP
            && category != ClanSystemMessageClassifier.SystemMessageType.PET_DROP
            && category != ClanSystemMessageClassifier.SystemMessageType.COLLECTION_LOG)
        {
            return;
        }

        String message = Text.removeTags(MessageSanitizer.sanitize(rawMessage, event.getType())).trim();
        if (message.isEmpty())
        {
            return;
        }

        String playerName = "";
        String itemName = "";
        String sourceName = "Clan Chat";
        long valueGp = 0L;
        if (category == ClanSystemMessageClassifier.SystemMessageType.DROP)
        {
            Optional<RareDropMessageParser.RareDrop> parsed =
                RareDropMessageParser.parseClanDrop(event.getType(), rawMessage);
            if (parsed.isPresent())
            {
                RareDropMessageParser.RareDrop drop = parsed.get();
                playerName = drop.getPlayerName();
                itemName = drop.getItemName();
                sourceName = drop.getSourceName();
                valueGp = drop.getValue();
            }
            else
            {
                playerName = extractPlayerName(message, " received a drop:");
            }
        }
        else if (category == ClanSystemMessageClassifier.SystemMessageType.RAID_DROP)
        {
            Optional<RareDropMessageParser.RareDrop> parsed =
                RareDropMessageParser.parseClanRaidDrop(event.getType(), rawMessage);
            if (parsed.isPresent())
            {
                RareDropMessageParser.RareDrop drop = parsed.get();
                playerName = drop.getPlayerName();
                itemName = drop.getItemName();
                sourceName = drop.getSourceName();
                valueGp = drop.getValue();
            }
            else
            {
                playerName = extractPlayerName(message, " received special loot from a raid:");
                sourceName = "Raid";
            }
        }
        else if (category == ClanSystemMessageClassifier.SystemMessageType.COLLECTION_LOG)
        {
            String marker = " received a new collection log item:";
            playerName = extractPlayerName(message, marker);
            int markerIndex = message.indexOf(marker);
            if (markerIndex >= 0)
            {
                itemName = message.substring(markerIndex + marker.length()).trim()
                    .replaceFirst("\\s*\\(\\d+\\s*/\\s*\\d+\\)$", "")
                    .replaceFirst("\\.$", "").trim();
            }
            sourceName = "Collection Log";
        }
        else
        {
            playerName = extractPlayerName(message, " has a funny feeling like");
            if (playerName.isEmpty())
            {
                playerName = extractPlayerName(message, " received a pet:");
            }
            if (playerName.isEmpty())
            {
                playerName = extractPlayerName(message, " has a pet:");
            }

            // OSRS pet-drop broadcast: "Player has a funny feeling like
            // they're being followed: Heron". The switch tag around the
            // pronoun is removed by Text.removeTags; the pet name remains.
            itemName = extractPetName(message);
            if (itemName.isEmpty())
            {
                itemName = "Pet";
            }
        }

        if (playerName.isEmpty())
        {
            log.debug("Skipping Clan achievement without a parsed player name: {}", message);
            return;
        }

        String localPlayerName = client.getLocalPlayer() == null
            ? "" : client.getLocalPlayer().getName();
        if (localPlayerName == null || localPlayerName.isEmpty()) return;
        final boolean ownAchievement = normalizeName(localPlayerName).equals(normalizeName(playerName));
        JsonObject body = new JsonObject();
        body.addProperty("token", token);
        body.addProperty("eventKey", sha256Hex(event.getTimestamp() + "|" + message));
        body.addProperty("category", category.name());
        body.addProperty("playerName", playerName);
        body.addProperty("localPlayerName", localPlayerName);
        body.addProperty("itemName", itemName);
        body.addProperty("valueGp", valueGp);
        body.addProperty("sourceName", sourceName);
        body.addProperty("rawMessage", message);
        body.addProperty("sourceTimestamp", Math.max(0, event.getTimestamp()));

        String base = getServerBase();
        if (base.isEmpty())
        {
            return;
        }
        final String shareItemName = itemName;
        final long shareValueGp = valueGp;
        Request request = MennicaNetwork.request(this)
            .url(base + "/api/clan/achievements/events")
            .header("Accept", "application/json")
            .post(RequestBody.create(JSON, gson.toJson(body)))
            .build();
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override
            public void onFailure(Call call, IOException exception)
            {
                log.debug("Could not send Clan achievement event", exception);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException
            {
                try (Response closeable = response)
                {
                    if (!closeable.isSuccessful() || closeable.body() == null)
                    {
                        log.debug("Clan achievement API returned HTTP {}", closeable.code());
                        return;
                    }
                    JsonObject payload = gson.fromJson(closeable.body().charStream(), JsonObject.class);
                    if (!ownAchievement || !running || !config.connectToWebsite() || !config.clanAchievementsEnabled() || !config.dropShareButtonEnabled()
                        || payload == null || !payload.has("canShare") || !payload.get("canShare").getAsBoolean()
                        || !payload.has("shareToken") || !payload.has("achievementId"))
                    {
                        return;
                    }
                    String shareToken = payload.get("shareToken").getAsString();
                    long achievementId = payload.get("achievementId").getAsLong();
                    if (shareToken.isEmpty() || achievementId <= 0L)
                    {
                        return;
                    }
                    synchronized (pendingDrops)
                    {
                        boolean queued = pendingDrops.stream().anyMatch(drop -> drop.achievementId == achievementId);
                        if (!queued)
                        {
                            pendingDrops.addLast(new PendingDrop(achievementId, shareToken, shareItemName, shareValueGp, config.dropShareDurationSeconds()));
                        }
                    }
                }
                catch (RuntimeException exception)
                {
                    log.debug("Invalid Clan achievement response", exception);
                }
            }
        });
    }

    /** Upload only the screenshot matching the pending manual share request. */
    void onScreenshotTaken(ScreenshotTaken event)
    {
        if (!running || !config.connectToWebsite() || !config.clanAchievementsEnabled() || !config.dropShareButtonEnabled()) return;
        PendingDrop pending = peekPendingDrop();
        if (pending == null || !pending.screenshotInProgress || event == null || event.getPath() == null
            || !event.getPath().getName().startsWith("MennicaDrop-" + pending.achievementId))
        {
            return;
        }
        BufferedImage screenshot = event.getScreenshot();
        if (screenshot == null)
        {
            pending.screenshotInProgress = false;
            return;
        }

        try (ByteArrayOutputStream output = new ByteArrayOutputStream())
        {
            ImageIO.write(screenshot, "png", output);
            JsonObject body = new JsonObject();
            body.addProperty("token", configManager.getConfiguration("mennica-radio", "skipPairingToken"));
            body.addProperty("achievementId", pending.achievementId);
            body.addProperty("shareToken", pending.shareToken);
            body.addProperty("imageBase64", Base64.getEncoder().encodeToString(output.toByteArray()));

            String base = getServerBase();
            if (base.isEmpty())
            {
                pending.screenshotInProgress = false;
                return;
            }
            Request request = MennicaNetwork.request(this)
                .url(base + "/api/clan/drops/share")
                .header("Accept", "application/json")
                .post(RequestBody.create(JSON, gson.toJson(body)))
                .build();
            serviceHttp.newCall(request).enqueue(new Callback()
            {
                @Override
                public void onFailure(Call call, IOException exception)
                {
                    pending.screenshotInProgress = false;
                    log.warn("Could not upload Clan drop screenshot", exception);
                    notifyUser("Drop screenshot upload failed. You can try sharing again.");
                }

                @Override
                public void onResponse(Call call, Response response) throws IOException
                {
                    try (Response closeable = response)
                    {
                        if (!closeable.isSuccessful())
                        {
                            pending.screenshotInProgress = false;
                            notifyUser("Drop screenshot upload failed. HTTP " + closeable.code());
                            return;
                        }
                        synchronized (pendingDrops)
                        {
                            pendingDrops.removeIf(drop -> drop.achievementId == pending.achievementId);
                        }
                        notifyUser("Drop screenshot shared with the clan gallery.");
                    }
                }
            });
        }
        catch (IOException | RuntimeException exception)
        {
            pending.screenshotInProgress = false;
            log.warn("Could not prepare Clan drop screenshot", exception);
            notifyUser("Could not prepare drop screenshot for upload.");
        }
    }

    /** Start capture only after an eligible user click and current consent checks. */
    private void captureNextDrop()
    {
        PendingDrop pending = peekPendingDrop();
        if (!running || !config.connectToWebsite() || !config.clanAchievementsEnabled() || pending == null || pending.screenshotInProgress || !config.dropShareButtonEnabled()
            || pending.expiresAt <= System.currentTimeMillis())
        {
            return;
        }
        String token = configManager.getConfiguration("mennica-radio", "skipPairingToken");
        if (token == null || token.isEmpty())
        {
            notifyUser("Pair RuneLite with the Mennica website before sharing a drop.");
            return;
        }
        pending.screenshotInProgress = true;
        try
        {
            imageCapture.takeScreenshot("Mennica Drops", "MennicaDrop-" + pending.achievementId,
                false, false, false);
        }
        catch (RuntimeException exception)
        {
            pending.screenshotInProgress = false;
            log.warn("Could not capture Clan drop screenshot", exception);
            notifyUser("Could not capture drop screenshot.");
        }
    }

    private PendingDrop peekPendingDrop()
    {
        synchronized (pendingDrops)
        {
            return pendingDrops.peekFirst();
        }
    }

    private String getServerBase()
    {
        return MennicaNetwork.serverBase(config.serverUrl());
    }

    private static String normalizeName(String name)
    {
        return (name == null ? "" : name).replace('_', ' ').replace('\u00a0', ' ').trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private void notifyUser(String message)
    {
        clientThread.invoke(() -> { if (running) client.addChatMessage(ChatMessageType.CONSOLE, "", message, null); });
    }

    static String extractPetName(String message)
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

    private static String sha256Hex(String value)
    {
        try
        {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest)
            {
                result.append(String.format(Locale.ROOT, "%02x", item & 0xff));
            }
            return result.toString();
        }
        catch (Exception exception)
        {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private final class DropShareOverlay extends Overlay
    {
        private Rectangle shareButton = new Rectangle();

        private DropShareOverlay()
        {
            super();
            setPosition(OverlayPosition.BOTTOM_LEFT);
            setLayer(OverlayLayer.ABOVE_WIDGETS);
            setMovable(true);
            setPreferredSize(new Dimension(92, 30));
        }

        @Override
        public Dimension render(Graphics2D graphics)
        {
            PendingDrop pending = peekPendingDrop();
            if (!running || !config.connectToWebsite() || !config.clanAchievementsEnabled() || pending == null || pending.screenshotInProgress || !config.dropShareButtonEnabled())
            {
                shareButton = new Rectangle();
                return null;
            }

            long remainingMs = pending.expiresAt - System.currentTimeMillis();
            if (remainingMs <= 0L)
            {
                synchronized (pendingDrops)
                {
                    pendingDrops.removeIf(drop -> drop.achievementId == pending.achievementId);
                }
                shareButton = new Rectangle();
                return null;
            }

            int width = 92;
            int height = 30;
            shareButton = new Rectangle(0, 2, 58, 25);
            Graphics2D g = (Graphics2D) graphics.create();
            float hue = (System.currentTimeMillis() % 3600L) / 3600.0f;
            Color accent = Color.getHSBColor(hue, 0.72f, 1.0f);
            g.setColor(new Color(20, 20, 20, 220));
            g.fillRoundRect(shareButton.x, shareButton.y, shareButton.width, shareButton.height, 5, 5);
            g.setStroke(new BasicStroke(1.6f));
            g.setColor(accent);
            g.drawRoundRect(shareButton.x, shareButton.y, shareButton.width, shareButton.height, 5, 5);
            g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
            g.setColor(Color.WHITE);
            g.drawString("Share", 14, 19);

            int seconds = (int) Math.ceil(remainingMs / 1000.0);
            int diameter = 22;
            int circleX = 66;
            int circleY = 3;
            g.setColor(new Color(25, 25, 25, 220));
            g.fillOval(circleX, circleY, diameter, diameter);
            g.setStroke(new BasicStroke(2.0f));
            g.setColor(accent);
            g.drawOval(circleX, circleY, diameter, diameter);
            String countdown = Integer.toString(Math.max(0, seconds));
            FontMetrics metrics = g.getFontMetrics();
            g.setColor(Color.WHITE);
            g.drawString(countdown, circleX + (diameter - metrics.stringWidth(countdown)) / 2,
                circleY + 15);
            g.dispose();
            return new Dimension(width, height);
        }

        private boolean isShareButtonAtCanvasPoint(java.awt.Point point)
        {
            PendingDrop pending = peekPendingDrop();
            if (!running || !config.connectToWebsite() || !config.clanAchievementsEnabled() || point == null || pending == null || pending.screenshotInProgress
                || !config.dropShareButtonEnabled() || pending.expiresAt <= System.currentTimeMillis()
                || shareButton.isEmpty())
            {
                return false;
            }
            Rectangle overlayBounds = getBounds();
            java.awt.Point localPoint = new java.awt.Point(
                point.x - overlayBounds.x,
                point.y - overlayBounds.y);
            return shareButton.contains(localPoint);
        }
    }

    private static final class PendingDrop
    {
        private final long achievementId;
        private final String shareToken;
        private final String itemName;
        @SuppressWarnings("unused")
        private final long valueGp;
        private final long expiresAt;
        private volatile boolean screenshotInProgress;

        private PendingDrop(long achievementId, String shareToken, String itemName, long valueGp, int durationSeconds)
        {
            this.achievementId = achievementId;
            this.shareToken = shareToken;
            this.itemName = itemName == null || itemName.isEmpty() ? "Drop" : itemName;
            this.valueGp = valueGp;
            this.expiresAt = System.currentTimeMillis() + Math.max(10, Math.min(120, durationSeconds)) * 1000L;
        }
    }
}
