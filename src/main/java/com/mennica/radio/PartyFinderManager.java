package com.mennica.radio;

import com.google.gson.*;
import java.awt.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import javax.inject.Inject;
import javax.swing.*;
import net.runelite.api.*;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.ui.*;
import okhttp3.*;

/**
 * Voluntary recruitment module. The client thread snapshots game state and manages tracked local chat messages; the executor sends API requests; Swing EDT builds and updates the sidebar. Only the organizer's voluntarily advertised world is sent during an active recruitment.
 */
public class PartyFinderManager
{
    @Inject private Client client;
    @Inject private ClientThread clientThread;
    @Inject private ConfigManager configManager;
    @Inject private ClientToolbar toolbar;
    @Inject private OkHttpClient http;
    // Reuse the restricted client throughout this module's active lifecycle.
    private OkHttpClient serviceHttp;
    @Inject private Gson gson;
    @Inject private MennicaRadioConfig config;
    @Inject private net.runelite.client.ui.overlay.OverlayManager overlays;
    @Inject private net.runelite.client.input.MouseManager mouseManager;
    private net.runelite.client.ui.overlay.Overlay buttons;
    private net.runelite.client.input.MouseAdapter mouse;
    private final Map<Rectangle, String> hitboxes = new LinkedHashMap<>();
    private String pressed;
    @Inject private net.runelite.client.game.ChatIconManager chatIcons;
    @Inject private net.runelite.client.eventbus.EventBus eventBus;
    private int yesIcon = -1, noIcon = -1, markerCounter;
    private static final java.util.regex.Pattern MARKER = java.util.regex.Pattern.compile("<col=02([0-9a-fA-F]{4})></col>");
    private final Map<Integer, TrackedLine> tracked = new LinkedHashMap<>();
    private final Set<String> actionableIds = new HashSet<>();
    private static final class TrackedLine
    {
        final String id, marker;
        final MessageNode node;
        String text;
        TrackedLine(String id, String marker, MessageNode node, String text)
        {
            this.id = id;
            this.marker = marker;
            this.node = node;
            this.text = text;
        }
    }
    private java.awt.image.BufferedImage icon(boolean yes)
    {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(14, 12, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(38, 33, 24));
        g.fillRoundRect(1, 1, 12, 10, 3, 3);
        g.setColor(yes?new Color(72, 235, 84):new Color(245, 72, 61));
        g.setStroke(new BasicStroke(2));
        if (yes)
        {
            g.drawLine(3, 6, 6, 8);
            g.drawLine(6, 8, 11, 3);
        } else
        {
            g.drawLine(4, 3, 10, 8);
            g.drawLine(10, 3, 4, 8);
        }
        g.dispose();
        return image;
    }
    private String tag(int index)
    {
        return "<img="+index+">";
    }
    private TrackedLine tracked(String text)
    {
        if (text == null)return null;
        java.util.regex.Matcher m = MARKER.matcher(text);
        if (!m.find())return null;
        return tracked.get(Integer.parseInt(m.group(1), 16));
    }
    private boolean actionable(TrackedLine line)
    {
        return config.partyFinderNotifications() && !inParty && line != null && actionableIds.contains(line.id) && !hidden.contains(line.id);
    }
    /** Create a local recruitment message with an internal marker used to identify only our own lines. */
    private MessageNode addTracked(String id, String text)
    {
        int key = (++markerCounter)&65535;
        String marker = String.format(java.util.Locale.ROOT, "<col=02%04x></col>", key);
        MessageNode node = client.addChatMessage(ChatMessageType.CLAN_MESSAGE, "", text, "");
        node.setValue(marker+text);
        node.setRuneLiteFormatMessage(null);
        tracked.put(key, new TrackedLine(id, marker, node, text));
        while (tracked.size()>256)tracked.remove(tracked.keySet().iterator().next());
        client.refreshChat();
        return node;
    }
    @net.runelite.client.eventbus.Subscribe
    /** Attach icons and hitboxes to currently visible marked chat lines. */
    public void onScriptPostFired(net.runelite.api.events.ScriptPostFired event)
    {
        if (event.getScriptId() != 84 || !running || !config.partyFinderEnabled() || !config.partyFinderNotifications() || inParty)return;
        int yes = chatIcons.chatIconIndex(yesIcon), no = chatIcons.chatIconIndex(noIcon);
        if (yes<0 || no<0)return;
        net.runelite.api.widgets.Widget scroll = client.getWidget(net.runelite.api.gameval.InterfaceID.Chatbox.SCROLLAREA);
        if (scroll == null || scroll.isHidden())return;
        net.runelite.api.widgets.Widget[] rows = scroll.getDynamicChildren();
        if (rows == null)return;
        net.runelite.api.clan.ClanChannel channel = client.getClanChannel(net.runelite.api.clan.ClanID.CLAN);
        String clan = channel == null?"Polska":channel.getName();
        if (clan == null || clan.isEmpty())clan = "Polska";
        java.util.regex.Pattern prefix = java.util.regex.Pattern.compile("\\[(?:<[^>]+>)*"+java.util.regex.Pattern.quote(clan)+"(?:<[^>]+>)*\\]", java.util.regex.Pattern.CASE_INSENSITIVE);
        String pair = tag(yes)+tag(no);
        for (int i = 0;i+3<rows.length;i += 4)
        {
            net.runelite.api.widgets.Widget msg = rows[i+1];
            if (msg == null || msg.isHidden())continue;
            TrackedLine line = tracked(msg.getText());
            if (!actionable(line))continue;
            boolean placed = false;
            for (int offset:new int[]
            {
                2, 0
            })
            {
                net.runelite.api.widgets.Widget name = rows[i+offset];
                if (name == null || name.isHidden() || name.getText() == null || name.getFont() == null)continue;
                java.util.regex.Matcher m = prefix.matcher(name.getText());
                if (m.find())
                {
                    // Preserve the original prefix slot; center both native icons inside it.
                    int originalWidth = name.getFont().getTextWidth(m.group());
                    int pairWidth = name.getFont().getTextWidth(pair);
                    int space = Math.max(1, name.getFont().getTextWidth(" "));
                    int pads = Math.max(0, (originalWidth-pairWidth)/space);
                    String centered = " ".repeat(pads/2)+pair+" ".repeat(pads-pads/2);
                    String replacement = m.replaceFirst(java.util.regex.Matcher.quoteReplacement(centered));
                    if (name.getFont().getTextWidth(replacement)>name.getWidth())
                        replacement = m.replaceFirst(java.util.regex.Matcher.quoteReplacement(" ".repeat(pads/2)+pair));
                    if (name.getFont().getTextWidth(replacement) <= name.getWidth())
                    {
                        name.setText(replacement);
                        name.revalidate();
                        placed = true;
                    }
                    break;
                }
            }
            if (!placed && msg.getFont() != null)
            {
                String original = msg.getText();
                if (!original.contains(pair) && msg.getFont().getTextWidth(original+" "+pair) <= msg.getWidth())
                {
                    msg.setText(original+" "+pair);
                    msg.revalidate();
                }
            }
        }
    }
    private void iconHits(net.runelite.api.widgets.Widget widget, Rectangle clip, TrackedLine line, int yes, int no)
    {
        if (widget == null || widget.isHidden() || widget.getText() == null || widget.getFont() == null)return;
        String raw = widget.getText();
        Rectangle b = widget.getBounds();
        for (int index:new int[]
        {
            yes, no
        })
        {
            int pos = raw.indexOf(tag(index));
            if (pos<0)continue;
            int x = b.x+widget.getFont().getTextWidth(raw.substring(0, pos));
            int baseline = widget.getFont().getBaseline();
            int y = b.y+Math.max(0, baseline-12);
            Rectangle rect = new Rectangle(x, y, 14, 12);
            if (clip.contains(rect) && b.contains(rect))hitboxes.put(rect, (index == yes?"join:":"hide:")+line.id);
        }
    }
    private ScheduledExecutorService executor;
    private ScheduledFuture<?> pollTask;
    private long observerRetryAt;
    private int observerFailures;
    private volatile PluginNotificationSocket partySocket;
    private long seenPartyRevision=Long.MIN_VALUE;
    private boolean leaderPushActive;
    private long leaderRevision=Long.MIN_VALUE;
    private JsonArray observerSnapshot;
    private long observerExpiry=Long.MAX_VALUE;
    void setPartySocket(PluginNotificationSocket socket){partySocket=socket;}
    private final PartyFinderPolling listCadence = new PartyFinderPolling();
    private final java.util.concurrent.atomic.AtomicBoolean listQueued = new java.util.concurrent.atomic.AtomicBoolean();
    private volatile boolean panelShowing;
    // Executor-owned cleanup marker, set before a mutation (including ambiguous failures).
    private boolean mayHaveMembership;
    private boolean membershipUncertain;
    private NavigationButton navigation;
    private PluginPanel panel;
    private JPanel list, creationForm;
    private JsonArray lastParties = new JsonArray();
    private JTextArea status;
    private JLabel summary;
    private JScrollPane partyScroll;
    // Each JVM/plugin instance has its own secret, never shared through RuneLite config.
    private final String token = newSessionToken();
    private static String newSessionToken()
    {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    private volatile boolean ownsRecruitment;
    private volatile boolean wasLoggedIn;
    private String rendered = "";
    private volatile String requestNotice = "";
    private volatile long noticeUntil;
    private volatile boolean running;
    private volatile boolean inParty;
    private final Set<String> hidden = ConcurrentHashMap.newKeySet();
    private final Map<String, Long> reminders = new HashMap<>();
    private final Map<String, MessageNode> messages = new HashMap<>();
    private final Map<String, String> previous = new HashMap<>();
    private final Map<String, String> active = new HashMap<>();

    public void start()
    {
        serviceHttp = MennicaNetwork.client(http);
        inParty = false;
        ownsRecruitment = false;
        wasLoggedIn = false;
        panelShowing = false;
        mayHaveMembership = false;
        membershipUncertain = false;
        listCadence.reset();
        listQueued.set(false);
        hidden.clear();
        String saved = configManager.getConfiguration("mennica-radio", "partyFinderMutedIds");
        if (saved != null)try
        {
            for (JsonElement item:gson.fromJson(saved, JsonArray.class))if (item.isJsonPrimitive() && item.getAsString().matches("[a-zA-Z0-9-]{1,80}"))hidden.add(item.getAsString());
        } catch (RuntimeException ignored)
        {
        }
        running = true;
        eventBus.register(this);
        if (yesIcon<0)yesIcon = chatIcons.registerChatIcon(icon(true));
        if (noIcon<0)noIcon = chatIcons.registerChatIcon(icon(false));
        buttons = new net.runelite.client.ui.overlay.Overlay()
        {
            {
                setPosition(net.runelite.client.ui.overlay.OverlayPosition.DYNAMIC);
                setLayer(net.runelite.client.ui.overlay.OverlayLayer.ABOVE_WIDGETS);
            }
            @Override public Dimension render(Graphics2D g)
            {
                synchronized (hitboxes)
                {
                    hitboxes.clear();
                    if (!running || !config.partyFinderEnabled() || !config.partyFinderNotifications() || inParty) return null;
                    net.runelite.api.widgets.Widget scroll = client.getWidget(net.runelite.api.gameval.InterfaceID.Chatbox.SCROLLAREA);
                    if (scroll == null || scroll.isHidden()) return null;
                    net.runelite.api.widgets.Widget[] children = scroll.getDynamicChildren();
                    if (children == null) return null;
                    Rectangle clip = scroll.getBounds();
                    int yes = chatIcons.chatIconIndex(yesIcon), no = chatIcons.chatIconIndex(noIcon);
                    if (yes<0 || no<0)return null;
                    for (int i = 0;i+3<children.length;i += 4)
                    {
                        net.runelite.api.widgets.Widget msg = children[i+1];
                        if (msg == null || msg.isHidden())continue;
                        TrackedLine line = tracked(msg.getText());
                        if (!actionable(line))continue;
                        iconHits(children[i+2], clip, line, yes, no);
                        iconHits(children[i], clip, line, yes, no);
                        iconHits(msg, clip, line, yes, no);
                    }
                }
                return null;
            }
        };
        overlays.add(buttons);
        mouse = new net.runelite.client.input.MouseAdapter()
        {
            private String hit(java.awt.event.MouseEvent e)
            {
                synchronized (hitboxes)
                {
                    for (Map.Entry<Rectangle, String> h:hitboxes.entrySet()) if (h.getKey().contains(e.getPoint())) return h.getValue();
                }
                return null;
            }
            @Override public java.awt.event.MouseEvent mousePressed(java.awt.event.MouseEvent e)
            {
                if (e.getButton() == 1 && (pressed = hit(e)) != null) e.consume();
                return e;
            }
            @Override public java.awt.event.MouseEvent mouseReleased(java.awt.event.MouseEvent e)
            {
                if (pressed != null)
                {
                    String action = pressed;
                    pressed = null;
                    e.consume();
                    if (action.equals(hit(e)))
                    {
                        String id = action.substring(5);
                        if (action.startsWith("join:"))
                        {
                            submit("join", id, "", 0);
                        } else hide(id);
                    }
                }
                return e;
            }
            @Override public java.awt.event.MouseEvent mouseClicked(java.awt.event.MouseEvent e)
            {
                if (hit(e) != null)e.consume();
                return e;
            }
        };
        mouseManager.registerMouseListener(mouse);
        executor = Executors.newSingleThreadScheduledExecutor();
        SwingUtilities.invokeLater(() ->
        {
            if (!running) return;
            buildSidebar();
            java.awt.image.BufferedImage icon = new java.awt.image.BufferedImage(24, 24, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = icon.createGraphics();
            new PartySymbol(24, GOLD, false).paintIcon(null, g, 0, 0);
            g.dispose();
            navigation = NavigationButton.builder().tooltip("Party Finder").icon(icon).panel(panel).build();
            toolbar.addNavigation(navigation);
        });
        // Local checks are cheap; the demand/lease policy gates actual HTTPS on the executor.
        pollTask = executor.scheduleWithFixedDelay(() -> submit("list", "", "", 0), 1, 1, TimeUnit.SECONDS);
    }
    /** Construct the Swing sidebar using the existing visual layout. */
    PluginPanel buildSidebar()
    {
        panel = new PluginPanel(false)
        {
        };
        panel.addHierarchyListener(event -> {
            if ((event.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0)
                panelShowing = panel.isShowing();
        });
        panelShowing = panel.isShowing();
        panel.setLayout(new BorderLayout());
        panel.setBackground(PANEL_BG);
        PartyPanelLayout.Stack content = new PartyPanelLayout.Stack();
        content.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        JPanel top = vertical();
        top.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 0));
        JPanel masthead = new PartyPanelLayout.Row(8);
        masthead.setOpaque(false);
        JLabel emblem = new JLabel(new PartySymbol(32, GOLD, false));
        masthead.add(emblem, BorderLayout.WEST);
        JPanel heading = vertical();
        heading.add(label("PARTY FINDER", 21, GOLD, true));
        heading.add(label("MENNICA", 14, MUTED, true));
        masthead.add(heading, BorderLayout.CENTER);
        top.add(masthead);
        top.add(Box.createVerticalStrut(10));
        JPanel form = vertical();
        creationForm = form;
        form.setOpaque(true);
        form.setBackground(CARD_BG);
        form.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(2, 0, 0, 0, GOLD), BorderFactory.createEmptyBorder(9, 8, 9, 8)));
        form.add(label("NOWA DRUZYNA", 17, GOLD, true));
        form.add(Box.createVerticalStrut(6));
        form.add(label("Aktywnosc / boss / raid", 15, MUTED, false));
        JTextField activity = new JTextField();
        activity.setFont(FontManager.getRunescapeFont().deriveFont(17f));
        activity.setPreferredSize(new Dimension(0, 32));
        activity.setToolTipText("Np. Nex, ToB, wycieczka klanowa");
        form.add(activity);
        form.add(Box.createVerticalStrut(6));
        JPanel capRow = new PartyPanelLayout.Row(6);
        capRow.add(label("Liczba miejsc", 15, MUTED, false), BorderLayout.CENTER);
        JSpinner capacity = new JSpinner(new SpinnerNumberModel(5, 2, 100, 1));
        capacity.setFont(FontManager.getRunescapeFont().deriveFont(17f));
        capacity.setPreferredSize(new Dimension(57, 32));
        capRow.add(capacity, BorderLayout.EAST);
        form.add(capRow);
        form.add(Box.createVerticalStrut(8));
        JButton create = actionButton("+ Rozpocznij nabor", GREEN, 38);
        create.addActionListener(e -> submit("create", "", activity.getText(), (Integer)capacity.getValue()));
        form.add(create);
        top.add(form);
        top.add(Box.createVerticalStrut(7));
        summary = label("OCZEKIWANIE NA DANE", 15, GOLD, true);
        top.add(summary);
        status = wrapped("Wlacz Party Finder w ustawieniach", 14, MUTED, false);
        top.add(status);
        content.add(top);
        content.add(Box.createVerticalStrut(8));
        list = vertical();
        content.add(list);
        partyScroll = new JScrollPane(content);
        partyScroll.setBorder(BorderFactory.createEmptyBorder());
        partyScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        partyScroll.getVerticalScrollBar().setUnitIncrement(20);
        partyScroll.getVerticalScrollBar().setPreferredSize(new Dimension(11, 0));
        partyScroll.getViewport().setBackground(PANEL_BG);
        partyScroll.setBackground(PANEL_BG);
        panel.add(partyScroll, BorderLayout.CENTER);
        rendered = "";
        if (lastParties.size()>0)render(lastParties);
        return panel;
    }
    public void stop()
    {
        running = false;
        panelShowing = false;
        if (pollTask != null)pollTask.cancel(false);
        MennicaNetwork.cancelCalls(http, this);
        eventBus.unregister(this);
        if (buttons != null) overlays.remove(buttons);
        if (mouse != null) mouseManager.unregisterMouseListener(mouse);
        synchronized (hitboxes)
        {
            hitboxes.clear();
        }
        if (executor != null) executor.shutdownNow();
        SwingUtilities.invokeLater(() ->
        {
            if (navigation != null) toolbar.removeNavigation(navigation);
        });
        clientThread.invoke(() ->
        {
            clearNotifications();
            hidden.clear();
            inParty = false;
        });
    }
    /** Snapshot game data on the client thread, then enqueue an API operation. */
    private void submit(String action, String id, String activity, int capacity)
    {
        if (!running || !config.partyFinderEnabled()) return;
        final boolean listAction = "list".equals(action);
        // Keep at most one scheduled/in-flight list across both threads.
        if (listAction && !listQueued.compareAndSet(false, true)) return;
        clientThread.invoke(() ->
        {
            boolean handedOff = false;
            try
            {
                if (!running || !config.partyFinderEnabled()) return;
                if (client.getGameState() != GameState.LOGGED_IN || client.getLocalPlayer() == null)
                {
                    if (wasLoggedIn && client.getGameState() != GameState.HOPPING && client.getGameState() != GameState.LOADING)
                    {
                        wasLoggedIn = false;
                        if (executor != null && !executor.isShutdown()) executor.execute(this::leaveSession);
                        clearNotifications();
                        inParty = false;
                        SwingUtilities.invokeLater(() -> render(new JsonArray()));
                    }
                    return;
                }
                wasLoggedIn = true;
                String name = ("create".equals(action) || "join".equals(action))?client.getLocalPlayer().getName():"";
                if (name == null || executor == null || executor.isShutdown()) return;
                int world = 0;
                if ("create".equals(action) || (listAction && ownsRecruitment))
                {
                    java.util.EnumSet<net.runelite.api.WorldType> types = client.getWorldType();
                    if (!net.runelite.api.WorldType.isPvpWorld(types) && !types.contains(net.runelite.api.WorldType.HIGH_RISK) && !types.contains(net.runelite.api.WorldType.BOUNTY) && !types.contains(net.runelite.api.WorldType.PVP_ARENA) && !types.contains(net.runelite.api.WorldType.SEASONAL)) world = client.getWorld();
                }
                final int selectedWorld = world;
                executor.execute(() -> {
                    try {
                        request(action, id, activity, capacity, name, selectedWorld);
                    } finally {
                        if (listAction) listQueued.set(false);
                    }
                });
                handedOff = true;
            }
            catch (RejectedExecutionException ignored) { /* Stopping. */ }
            finally
            {
                if (listAction && !handedOff) listQueued.set(false);
            }
        });
    }
    private static final class ApiResult
    {
        final int code;
        final JsonObject body;
        ApiResult(int code, JsonObject body)
        {
            this.code = code;
            this.body = body;
        }
        boolean ok()
        {
            return code >= 200 && code<300;
        }
        JsonArray parties()
        {
            return body == null?null:body.getAsJsonArray("parties");
        }
    }
    /** Serialize only the fields needed by the selected recruitment action. */
    private ApiResult call(String action, String id, String activity, int capacity, String name, String session, int selectedWorld) throws java.io.IOException
    {
        JsonObject body = new JsonObject();
        body.addProperty("token", session);
        body.addProperty("action", action);
        if (("create".equals(action) || ("list".equals(action) && ownsRecruitment)) && selectedWorld >= 301) body.addProperty("world", selectedWorld);
        if ("create".equals(action) || "join".equals(action)) body.addProperty("name", name);
        if ("create".equals(action))
        {
            body.addProperty("activity", activity);
            body.addProperty("capacity", capacity);
        }
        if (!id.isEmpty()) body.addProperty("id", id);
        Request req = MennicaNetwork.request(this).url("https://miednica.site/api/party-finder").post(RequestBody.create(MediaType.parse("application/json"), gson.toJson(body))).build();
        try (Response response = serviceHttp.newCall(req).execute())
        {
            JsonObject json = response.body() == null?null:gson.fromJson(response.body().string(), JsonObject.class);
            return new ApiResult(response.code(), json);
        }
    }
    /** Release an organizer's recruitment and any joined membership on logout or opt-out. */
    private void leaveSession()
    {
        listCadence.reset();
        observerFailures=0;observerRetryAt=0;
        observerSnapshot=null;seenPartyRevision=Long.MIN_VALUE;observerExpiry=Long.MAX_VALUE;leaderPushActive=false;leaderRevision=Long.MIN_VALUE;
        try
        {
            if (!mayHaveMembership && !membershipUncertain && !ownsRecruitment && !inParty) return;
            membershipUncertain = true;
            ApiResult result = call("cancel", "", "", 0, "", token, 0);
            if (!result.ok() || result.parties() == null)return;
            boolean clean = result.parties().size() < 100; // A truncated list cannot prove absence.
            for (JsonElement e:result.parties())
            {
                JsonObject party = e.getAsJsonObject();
                if (party.get("joined").getAsBoolean() && !party.get("owned").getAsBoolean())
                    clean &= call("leave", party.get("id").getAsString(), "", 0, "", token, 0).ok();
            }
            if (clean) {
                mayHaveMembership = false;
                membershipUncertain = false;
            }
        } catch (Exception ignored)
        {
            /* A leader's abandoned party expires on the server. */
        }
        finally
        {
            ownsRecruitment = false;
            inParty = false;
        }
    }
    /** Handle the API response and refresh the organizer/member state. */
    private void request(String action, String id, String activity, int capacity, String name, int selectedWorld)
    {
        if (!running || !config.partyFinderEnabled() || !wasLoggedIn)return;
        try
        {
            if ("list".equals(action))
            {
                if (!ownsRecruitment && !inParty && !membershipUncertain && observerFailures>0 && System.nanoTime()-observerRetryAt<0) return;
                int interval = PartyFinderPolling.intervalSeconds(
                    panelShowing, ownsRecruitment || inParty || membershipUncertain,
                    config.partyFinderNotifications(), config.partyFinderReminderSeconds());
                final long now = System.nanoTime();
                PluginNotificationSocket socket=partySocket;
                boolean leaderPush=false;
                if(ownsRecruitment && socket!=null){
                    socket.tickPartyLease(token,selectedWorld,now);
                    leaderPush=socket.leaseHealthy(now);
                }
                if(leaderPush!=leaderPushActive){listCadence.reset();leaderPushActive=leaderPush;leaderRevision=Long.MIN_VALUE;}
                if(leaderPush){
                    long revision=socket.partyRevision();
                    if(revision!=leaderRevision){listCadence.reset();leaderRevision=revision;}
                    interval=300;
                    action="peek";
                }
                boolean push=interval>0 && !ownsRecruitment && !membershipUncertain && socket!=null && socket.partyReady();
                if(push){
                    refreshObserverLeases(socket);
                    long revision=socket.partyRevision();
                    boolean changed=revision!=seenPartyRevision || System.currentTimeMillis()>=observerExpiry;
                    if(changed)listCadence.reset();
                    interval=300;
                    if(!listCadence.isDue(now,interval,false,0)){
                        if(observerSnapshot!=null){final JsonArray cached=observerSnapshot;clientThread.invoke(()->{if(running && wasLoggedIn && config.partyFinderEnabled())announce(cached);});}
                        return;
                    }
                    seenPartyRevision=revision;action="peek";
                }else{if(seenPartyRevision!=Long.MIN_VALUE)listCadence.reset();seenPartyRevision=Long.MIN_VALUE;observerSnapshot=null;observerExpiry=Long.MAX_VALUE;}
                if (!listCadence.isDue(now, interval, ownsRecruitment && !leaderPush, selectedWorld)) return;
                listCadence.attempted(now, interval, ownsRecruitment && !leaderPush, selectedWorld);
            }
            if (inParty && ("join".equals(action) || "create".equals(action)))
            {
                showStatus("Najpierw opusc obecna druzyne");
                return;
            }
            if ("create".equals(action) || "join".equals(action))
            {
                mayHaveMembership = true;
                membershipUncertain = true;
            }
            ApiResult result = call(action, id, activity, capacity, name, token, selectedWorld);
            if ("peek".equals(action) && !result.ok()) {seenPartyRevision=Long.MIN_VALUE;observerSnapshot=null;observerExpiry=Long.MAX_VALUE;result=call("list",id,activity,capacity,name,token,selectedWorld);}
            if (!result.ok())
            {
                if ("list".equals(action) || "peek".equals(action)) deferObserverRetry();
                showStatus(result.code == 409?"Druzyna pelna lub nalezysz juz do druzyny":"Blad API: "+result.code);
                return;
            }
            JsonArray parties = result.parties();
            if (parties == null){if ("list".equals(action) || "peek".equals(action)) deferObserverRetry();return;}
            observerFailures=0;observerRetryAt=0;
            boolean member = hasParty(parties);
            if (member) mayHaveMembership = true;
            else if (parties.size() < 100) mayHaveMembership = false;
            membershipUncertain = !member && parties.size() >= 100 && mayHaveMembership;
            if (!running || !config.partyFinderEnabled() || !wasLoggedIn) return;
            ownsRecruitment = false;
            for (JsonElement element : parties) if (element.getAsJsonObject().get("owned").getAsBoolean())
            {
                ownsRecruitment = true;
                break;
            }
            if("peek".equals(action)){
                observerSnapshot=parties;observerExpiry=Long.MAX_VALUE;
                for(JsonElement e:parties){JsonElement expires=e.getAsJsonObject().get("expires");if(expires!=null&&!expires.isJsonNull())observerExpiry=Math.min(observerExpiry,expires.getAsLong());}
            }
            publish(parties);
        } catch (Exception e)
        {
            if("peek".equals(action)){seenPartyRevision=Long.MIN_VALUE;observerSnapshot=null;observerExpiry=Long.MAX_VALUE;}
            if ("list".equals(action) || "peek".equals(action)) deferObserverRetry();
            showStatus("Brak polaczenia z Party Finder");
        }
    }
    private void deferObserverRetry()
    {
        if (ownsRecruitment || inParty || membershipUncertain) return;
        observerFailures=Math.min(4,observerFailures+1);
        observerRetryAt=System.nanoTime()+TimeUnit.SECONDS.toNanos(5L << (observerFailures-1));
    }
    private void refreshObserverLeases(PluginNotificationSocket socket)
    {
        if(observerSnapshot==null)return;
        java.util.Map<String,JsonObject> leases=socket.partyLeaseSnapshot();
        JsonArray updated=new JsonArray();
        boolean changed=false;
        observerExpiry=Long.MAX_VALUE;
        for(JsonElement e:observerSnapshot){
            JsonObject p=e.getAsJsonObject();
            JsonObject delta=leases.get(p.get("id").getAsString());
            long expiry=p.get("expires").getAsLong();
            if(delta!=null && delta.get("expires").getAsLong()>expiry){
                JsonObject copy=new com.google.gson.JsonParser().parse(p.toString()).getAsJsonObject();
                expiry=delta.get("expires").getAsLong();
                copy.addProperty("expires",expiry);
                copy.add("world",delta.get("world"));
                changed=true;p=copy;
            }
            observerExpiry=Math.min(observerExpiry,expiry);
            updated.add(p);
        }
        if(changed){observerSnapshot=updated;publish(updated);}
    }
    private static boolean hasParty(JsonArray parties)
    {
        for (JsonElement e:parties)
        {
            JsonObject p = e.getAsJsonObject();
            if (p.get("owned").getAsBoolean() || p.get("joined").getAsBoolean())return true;
        }
        return false;
    }
    /** Send the new roster to the client thread and Swing EDT. */
    private void publish(JsonArray parties)
    {
        inParty = hasParty(parties);
        clientThread.invoke(() ->
        {
            if (running && config.partyFinderEnabled() && wasLoggedIn)announce(parties);
        });
        SwingUtilities.invokeLater(() ->
        {
            if (running && config.partyFinderEnabled() && wasLoggedIn)render(parties);
        });
    }
    private void showStatus(String s)
    {
        requestNotice = s;
        noticeUntil = System.currentTimeMillis()+8000;
        SwingUtilities.invokeLater(() ->
        {
            if (status != null)status.setText(s);
        });
    }
    private static String plainChatText(String text, int limit)
    {
        String safe = text.replace("<", "").replace(">", "").replaceAll("[\\p{Cntrl}]", " ").trim();
        return safe.substring(0, Math.min(limit, safe.length()));
    }
    private String line(JsonObject p)
    {
        return plainChatText(p.get("organizer").getAsString(), 12)+" organizuje ekipe na "+plainChatText(p.get("activity").getAsString(), 60)+" ["+p.getAsJsonArray("members").size()+"/"+p.get("capacity").getAsInt()+"]";
    }
    /** Generate or update local reminders without sending game chat. */
    private void announce(JsonArray parties)
    {
        if (client.getGameState() != GameState.LOGGED_IN)return;
        if (!config.partyFinderNotifications())return;
        boolean member = hasParty(parties);
        long now = System.currentTimeMillis();
        Set<String> before = new HashSet<>(actionableIds);
        actionableIds.clear();
        active.clear();
        Map<String, String> latest = new HashMap<>();
        Set<String> ids = new HashSet<>();
        for (JsonElement element:parties)
        {
            JsonObject p = element.getAsJsonObject();
            String id = p.get("id").getAsString(), text = line(p);
            ids.add(id);
            latest.put(id, text);
            boolean full = p.getAsJsonArray("members").size() >= p.get("capacity").getAsInt();
            boolean owned = p.get("owned").getAsBoolean(), joined = p.get("joined").getAsBoolean();
            if (!member && !owned && !joined && !full && !hidden.contains(id))
            {
                actionableIds.add(id);
                active.put(text, id);
            }
        }
        boolean changed = !before.equals(actionableIds);
        Iterator<TrackedLine> it = tracked.values().iterator();
        while (it.hasNext())
        {
            TrackedLine entry = it.next();
            if (!Objects.equals(entry.node.getValue(), entry.marker+entry.text))
            {
                it.remove();
                continue;
            }
            String updated = latest.get(entry.id);
            if (updated != null && !updated.equals(entry.text))
            {
                entry.text = updated;
                entry.node.setValue(entry.marker+updated);
                entry.node.setRuneLiteFormatMessage(null);
                changed = true;
            }
        }
        for (JsonElement element:parties)
        {
            JsonObject p = element.getAsJsonObject();
            String id = p.get("id").getAsString(), text = line(p);
            long interval = Math.max(5, config.partyFinderReminderSeconds())*1000L;
            if (hidden.contains(id))continue;
            if (!actionableIds.contains(id))
            {
                if (!text.equals(previous.get(id)))
                {
                    addTracked(id, text);
                    previous.put(id, text);
                }
                messages.remove(id);
                continue;
            }
            if (!messages.containsKey(id) || now-reminders.getOrDefault(id, 0L) >= interval)
            {
                messages.put(id, addTracked(id, text));
                reminders.put(id, now);
            }
            previous.put(id, text);
        }
        reminders.keySet().retainAll(ids);
        messages.keySet().retainAll(ids);
        previous.keySet().retainAll(ids);
        if (hidden.retainAll(ids))saveMuted();
        if (changed)client.refreshChat();
    }
    @net.runelite.client.eventbus.Subscribe
    public void onConfigChanged(net.runelite.client.events.ConfigChanged event)
    {
        if (!"mennica-radio".equals(event.getGroup()) || !event.getKey().startsWith("partyFinder"))return;
        if (!event.getKey().equals("partyFinderEnabled") && !event.getKey().equals("partyFinderNotifications"))return;
        clientThread.invoke(() ->
        {
            if (!config.partyFinderEnabled() || !config.partyFinderNotifications())clearNotifications();
            if (!config.partyFinderEnabled())
            {
                MennicaNetwork.cancelCalls(http, this);
                if (executor != null && !executor.isShutdown() && wasLoggedIn)executor.execute(this::leaveSession);
                wasLoggedIn = false;
                inParty = false;
                ownsRecruitment = false;
                SwingUtilities.invokeLater(() -> render(new JsonArray()));
            }
            else submit("list", "", "", 0);
        });
    }
    public void addMenu(String text)
    {
        if (!config.partyFinderNotifications() || inParty)return;
        String id = active.get(text);
        if (id == null || hidden.contains(id)) return;
        client.createMenuEntry(-1).setOption("Dolacz do ekipy").setType(MenuAction.RUNELITE).onClick(e -> submit("join", id, "", 0));
        client.createMenuEntry(-1).setOption("Wycisz przypomnienia").setType(MenuAction.RUNELITE).onClick(e -> hide(id));
    }
    boolean isMuted(String id)
    {
        return hidden.contains(id);
    }
    // Muting affects only this local recruitment and never changes party membership.
    void muteRecruitment(String id)
    {
        hidden.add(id);
        actionableIds.remove(id);
        active.values().removeIf(id::equals);
    }
    private void saveMuted()
    {
        configManager.setConfiguration("mennica-radio", "partyFinderMutedIds", gson.toJson(new TreeSet<>(hidden)));
    }
    // Remove only our tagged nodes from the native Clan Message buffer.
    // The buffer recycles nodes, so verify their current marker before removal.
    /** Remove tracked nodes for the selected recruitment only. */
    private void removeNotifications(String id)
    {
        ChatLineBuffer buffer = client.getChatLineMap().get(ChatMessageType.CLAN_MESSAGE.getType());
        if (buffer != null)
        {
            for (MessageNode node:buffer.getLines().clone())
            {
                if (node == null)continue;
                TrackedLine line = tracked(node.getValue());
                if (line != null && line.node == node && (id == null || id.equals(line.id))
                    && Objects.equals(node.getValue(), line.marker+line.text))buffer.removeMessageNode(node);
            }
        }
        tracked.values().removeIf(line -> id == null || id.equals(line.id));
    }
    /** Remove tracked plugin messages and reset notification state. */
    private void clearNotifications()
    {
        removeNotifications(null);
        reminders.clear();
        messages.clear();
        previous.clear();
        active.clear();
        actionableIds.clear();
        synchronized (hitboxes)
        {
            hitboxes.clear();
        }
        if (client.getGameState() == GameState.LOGGED_IN)client.refreshChat();
    }
    /** Mute a recruitment locally without preventing sidebar access. */
    private void hide(String id)
    {
        clientThread.invoke(() ->
        {
            muteRecruitment(id);
            removeNotifications(id);
            reminders.remove(id);
            messages.remove(id);
            previous.remove(id);
            saveMuted();
            synchronized (hitboxes)
            {
                hitboxes.values().removeIf(action -> action.equals("join:"+id) || action.equals("hide:"+id));
            }
            client.refreshChat();
            SwingUtilities.invokeLater(() ->
            {
                if (running)render(lastParties);
            });
        });
    }
    private static final Color PANEL_BG = new Color(30, 30, 30), CARD_BG = new Color(40, 40, 40), INSET = new Color(31, 31, 31);
    private static final Color GOLD = new Color(240, 185, 78), MUTED = new Color(165, 165, 165), GREEN = new Color(64, 123, 76), RED = new Color(136, 62, 54), WHITE = new Color(236, 234, 228);
    private JPanel vertical()
    {
        return new PartyPanelLayout.Stack();
    }
    private JLabel label(String text, int size, Color color, boolean bold)
    {
        JLabel l = new JLabel(text);
        l.putClientProperty("html.disable", Boolean.TRUE);
        l.setForeground(color);
        l.setFont((bold?FontManager.getRunescapeBoldFont():FontManager.getRunescapeFont()).deriveFont((float)size));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
    private JTextArea wrapped(String text, int size, Color color, boolean bold)
    {
        JTextArea t = new JTextArea(text);
        t.setOpaque(false);
        t.setEditable(false);
        t.setFocusable(false);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setForeground(color);
        t.setBorder(null);
        t.setFont((bold?FontManager.getRunescapeBoldFont():FontManager.getRunescapeFont()).deriveFont((float)size));
        return t;
    }
    private JButton actionButton(String text, Color color, int height)
    {
        JButton b = new JButton(text);
        b.setBackground(color);
        b.setForeground(WHITE);
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(color.brighter()), BorderFactory.createEmptyBorder(4, 5, 4, 5)));
        b.setFont(FontManager.getRunescapeBoldFont().deriveFont(16f));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        b.setPreferredSize(new Dimension(0, height));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }
    private void section(String text)
    {
        JPanel p = new PartyPanelLayout.Row(3);
        p.setOpaque(false);
        p.setBorder(BorderFactory.createEmptyBorder(8, 0, 5, 0));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(label(text, 15, GOLD, true), BorderLayout.WEST);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        list.add(p);
    }
    private void empty(String text)
    {
        JTextArea l = wrapped(text, 15, MUTED, false);
        l.setBorder(BorderFactory.createEmptyBorder(5, 4, 9, 4));
        list.add(l);
    }
    JPanel card(JsonObject p)
    {
        return card(p, false);
    }
    private JPanel card(JsonObject p, boolean member)
    {
        String id = p.get("id").getAsString();
        boolean owned = p.get("owned").getAsBoolean(), joined = p.get("joined").getAsBoolean();
        int count = p.getAsJsonArray("members").size(), capacity = p.get("capacity").getAsInt();
        boolean full = count >= capacity;
        Color accent = owned?GOLD:joined?new Color(115, 177, 128):full?MUTED:new Color(108, 158, 115);
        JPanel card = vertical();
        card.setOpaque(true);
        card.setBackground(CARD_BG);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(2, 1, 1, 1, accent.darker()), BorderFactory.createEmptyBorder(8, 7, 8, 7)));
        JPanel tagRow = new PartyPanelLayout.Row(4);
        tagRow.setOpaque(false);
        JTextArea state = wrapped(owned?"TWOJA DRUZYNA":joined?"TWOJA EKIPA":full?"PELNA":"NABOR OTWARTY", 15, accent, true);
        tagRow.add(state, BorderLayout.CENTER);
        card.add(tagRow);
        card.add(Box.createVerticalStrut(5));
        JPanel title = new PartyPanelLayout.Row(6);
        title.setOpaque(false);
        JLabel emblem = new JLabel(new PartySymbol(24, accent, false));
        title.add(emblem, BorderLayout.WEST);
        JTextArea activity = wrapped(p.get("activity").getAsString(), 20, WHITE, true);
        title.add(activity, BorderLayout.CENTER);
        card.add(title);
        JPanel worldBand = new PartyPanelLayout.Row(4);
        worldBand.setBackground(INSET);
        worldBand.setBorder(BorderFactory.createEmptyBorder(5, 7, 5, 7));
        worldBand.add(label("WORLD", 17, GOLD, true), BorderLayout.WEST);
        String world = p.has("world") && !p.get("world").isJsonNull()?p.get("world").getAsString():"?";
        JLabel worldLabel = label(world, 30, GOLD, true);
        worldLabel.setHorizontalAlignment(SwingConstants.RIGHT);
        worldBand.add(worldLabel, BorderLayout.EAST);
        card.add(Box.createVerticalStrut(6));
        card.add(worldBand);
        JPanel countRow = new PartyPanelLayout.Row(4);
        countRow.setOpaque(false);
        countRow.add(label("SKLAD", 15, MUTED, true), BorderLayout.WEST);
        countRow.add(label(count+" / "+capacity, 18, full?GOLD:WHITE, true), BorderLayout.EAST);
        card.add(Box.createVerticalStrut(8));
        card.add(countRow);
        card.add(Box.createVerticalStrut(3));
        card.add(new PartySlots(count, capacity, accent));
        card.add(Box.createVerticalStrut(7));
        JPanel roster = vertical();
        roster.setOpaque(true);
        roster.setBackground(INSET);
        roster.setBorder(BorderFactory.createEmptyBorder(4, 5, 4, 5));
        String organizer = p.get("organizer").getAsString();
        int memberIndex = 0;
        for (JsonElement n:p.getAsJsonArray("members"))
        {
            String name = n.getAsString();
            boolean leader = memberIndex++ == 0;
            JPanel row = new PartyPanelLayout.Row(5);
            row.setOpaque(false);
            row.setBorder(BorderFactory.createEmptyBorder(3, 2, 3, 2));
            JLabel player = label(name, 16, leader?GOLD:WHITE, leader);
            player.setIcon(new PartySymbol(14, leader?GOLD:new Color(132, 170, 140), leader));
            row.add(player, BorderLayout.CENTER);
            if (leader)row.add(label("LIDER", 13, GOLD, true), BorderLayout.EAST);
            roster.add(row);
        }
        card.add(roster);
        card.add(Box.createVerticalStrut(8));
        JButton main = actionButton(owned?"Anuluj nabor":joined?"Opusc druzyne":member?"Masz juz druzyne":full?"Brak miejsc":"Dolacz do druzyny", owned || joined?RED:GREEN, 36);
        main.setEnabled(owned || joined || (!member && !full));
        main.addActionListener(e -> submit(owned?"cancel":joined?"leave":"join", id, "", 0));
        card.add(main);
        if (!owned && !joined)
        {
            card.add(Box.createVerticalStrut(5));
            if (isMuted(id))card.add(wrapped("Powiadomienia wyciszone", 14, MUTED, false));
            else
            {
                JButton hide = actionButton("Wycisz przypomnienia", new Color(68, 68, 68), 32);
                hide.addActionListener(e -> hide(id));
                card.add(hide);
            }
        }
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        // Keep individual cards naturally sized in the scrolling RuneLite sidebar.
        return card;
    }
    /** Render the latest recruitment snapshot on the Swing event dispatch thread. */
    void render(JsonArray parties)
    {
        lastParties = parties;
        if (list == null)return;
        long now = System.currentTimeMillis();
        if (status != null)status.setText(now<noticeUntil?requestNotice:"Polaczono z miednica.site");
        JsonArray stable = parties.deepCopy();
        for (JsonElement e:stable)e.getAsJsonObject().remove("expires");
        String snapshot = stable.toString()+new TreeSet<>(hidden);
        if (snapshot.equals(rendered))return;
        rendered = snapshot;
        int scroll = partyScroll == null?0:partyScroll.getVerticalScrollBar().getValue();
        java.util.List<JsonObject> mine = new ArrayList<>(), available = new ArrayList<>();
        for (JsonElement e:parties)
        {
            JsonObject p = e.getAsJsonObject();
            if (p.get("owned").getAsBoolean() || p.get("joined").getAsBoolean())mine.add(p);
            else available.add(p);
        }
        available.sort(Comparator.comparing(p -> p.getAsJsonArray("members").size() >= p.get("capacity").getAsInt()));
        if (creationForm != null)creationForm.setVisible(mine.isEmpty());
        if (summary != null)summary.setText("AKTYWNE DRUZYNY");
        list.removeAll();
        section("MOJA DRUZYNA");
        if (mine.isEmpty())empty("Nie nalezysz do zadnej druzyny.");
        for (JsonObject p:mine)
        {
            list.add(card(p));
            list.add(Box.createVerticalStrut(8));
        }
        section("INNE DRUZYNY");
        if (available.isEmpty())empty("Brak aktywnych rekrutacji.");
        for (JsonObject p:available)
        {
            list.add(card(p, !mine.isEmpty()));
            list.add(Box.createVerticalStrut(8));
        }
        list.revalidate();
        list.repaint();
        if (partyScroll != null)
        {
            partyScroll.getViewport().getView().revalidate();
            partyScroll.revalidate();
            partyScroll.repaint();
            SwingUtilities.invokeLater(() -> partyScroll.getVerticalScrollBar().setValue(scroll));
        }
    }
    private static final class PartySlots extends JComponent
    {
        private final int count, capacity, columns, rows;
        private final Color accent;
        PartySlots(int count, int capacity, Color accent)
        {
            this.count = count;
            this.capacity = capacity;
            this.accent = accent;
            columns = Math.min(12, capacity);
            rows = (capacity+columns-1)/columns;
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setPreferredSize(new Dimension(160, rows*17-3));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, rows*13-2));
            setToolTipText(count+" zajetych z "+capacity+" miejsc");
        }
        @Override protected void paintComponent(Graphics graphics)
        {
            Graphics2D g = (Graphics2D)graphics.create();
            try
            {
                int gap = 3, space = Math.max(columns, getWidth()-(columns-1)*gap);
                for (int i = 0;i<capacity;i++)
                {
                    int col = i%columns, x = col*space/columns+col*gap, y = (i/columns)*17, w = (col+1)*space/columns-col*space/columns;
                    Color c = i<count?(i == 0?GOLD:accent):new Color(57, 57, 57);
                    g.setPaint(new GradientPaint(x, y, c.brighter(), x, y+14, c.darker()));
                    g.fillRect(x, y, w, 14);
                    g.setColor(i<count?c.brighter():new Color(77, 77, 77));
                    g.drawRect(x, y, w-1, 13);
                    if (i<count && w>7)
                    {
                        g.setColor(c.brighter());
                        g.drawLine(x+2, y+2, x+w-3, y+2);
                    }
                }
            } finally
            {
                g.dispose();
            }
        }
    }
    private static final class PartySymbol implements Icon
    {
        private final int size;
        private final Color color;
        private final boolean crown;
        PartySymbol(int size, Color color, boolean crown)
        {
            this.size = size;
            this.color = color;
            this.crown = crown;
        }
        public int getIconWidth()
        {
            return size;
        }
        public int getIconHeight()
        {
            return size;
        }
        public void paintIcon(Component c, Graphics graphics, int x, int y)
        {
            Graphics2D g = (Graphics2D)graphics.create();
            try
            {
                g.translate(x, y);
                g.scale(size/24.0, size/24.0);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (crown)
                {
                    g.setColor(color);
                    g.fillPolygon(new int[]
                    {
                        2, 5, 11, 16, 22, 19, 5
                    }, new int[]
                    {
                        6, 11, 3, 11, 6, 19, 19
                    }, 7);
                    g.setColor(color.darker());
                    g.fillRect(5, 19, 14, 2);
                }
                else
                {
                    g.setColor(color.darker().darker());
                    g.fillPolygon(new int[]
                    {
                        12, 22, 21, 17, 12, 7, 3, 2
                    }, new int[]
                    {
                        1, 5, 15, 20, 23, 20, 15, 5
                    }, 8);
                    g.setColor(color);
                    g.drawPolygon(new int[]
                    {
                        12, 22, 21, 17, 12, 7, 3, 2
                    }, new int[]
                    {
                        1, 5, 15, 20, 23, 20, 15, 5
                    }, 8);
                    g.fillOval(9, 5, 6, 6);
                    g.fillOval(4, 8, 5, 5);
                    g.fillOval(15, 8, 5, 5);
                    g.fillRoundRect(8, 12, 8, 7, 3, 3);
                    g.fillRoundRect(3, 14, 5, 4, 2, 2);
                    g.fillRoundRect(16, 14, 5, 4, 2, 2);
                }
            } finally
            {
                g.dispose();
            }
        }
    }
}
