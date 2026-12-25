package com.mennica.radio;

import com.google.gson.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.image.BufferedImage;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import javax.inject.Inject;
import javax.swing.*;
import net.runelite.api.*;
import net.runelite.api.gameval.SpriteID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.ui.*;
import net.runelite.client.ui.overlay.*;
import net.runelite.client.util.LinkBrowser;
import okhttp3.*;

/**
 * Read-only clan calendar and coffer overlay. A session epoch rejects stale network responses after login transitions. Network work runs off the client thread; the original Events action remains available and a separate context menu opens the board.
 */
public class AnnouncementBoardManager
{
    @Inject private Client client;
    @Inject private ClientThread clientThread;
    @Inject private ConfigManager settings;
    @Inject private MennicaRadioConfig config;
    @Inject private OkHttpClient http;
    // Reuse the restricted client throughout this module's active lifecycle.
    private OkHttpClient serviceHttp;
    @Inject private Gson gson;
    @Inject private OverlayManager overlays;
    @Inject private SpriteManager sprites;
    @Inject private net.runelite.client.eventbus.EventBus eventBus;
    private QuestJournalSkin skin;
    private volatile boolean skinReady;
    private volatile boolean displayedFrame, dailyPending;
    private long skinWaitStarted;
    private volatile boolean sessionActive, autoHandled;
    private volatile long sessionEpoch, cofferRefreshAt;
    private volatile String cofferValue;
    private volatile PluginNotificationSocket cofferSocket;
    void setCofferSocket(PluginNotificationSocket socket){cofferSocket=socket;}
    private boolean cofferPushActive;
    private int cofferFailures;
    private long cofferUpdatedAt=-1;
    private void applyCoffer(PluginNotificationSocket.CofferSnapshot snapshot){
        if(snapshot!=null && snapshot.updatedAt>=cofferUpdatedAt){cofferUpdatedAt=snapshot.updatedAt;cofferValue=snapshot.value;}
    }

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AnnouncementBoardManager.class);
    private long skinRetry;
    private boolean showingList;
    @Inject private net.runelite.client.input.MouseManager mouseManager;
    @Inject private net.runelite.client.input.KeyManager keyManager;
    private ScheduledExecutorService executor;
    private ScheduledFuture<?> pollTask;
    private Overlay overlay;
    private net.runelite.client.input.MouseAdapter mouse;
    private net.runelite.client.input.MouseWheelListener wheel;
    private net.runelite.client.input.KeyListener keys;
    private volatile boolean open, running, loading, requestedOpen;
    private volatile boolean worldReady;
    private volatile long openedAt, retryAfter;
    private volatile String error = "";
    private volatile java.util.List<JsonObject> events = Collections.emptyList();
    private volatile int page, scrollY, maxScroll;
    private Rectangle scrollbarTrack = new Rectangle(), scrollbarThumb = new Rectangle();
    private int scrollGrab = -1;
    private volatile int boardX = -1, boardY = -1;
    private java.awt.Point dragOffset;
    private boolean captured;
    private Rectangle frame = new Rectangle(), header = new Rectangle(), contentArea = new Rectangle();
    private final Map<Rectangle, Runnable> hits = new LinkedHashMap<>();
    private final Map<Integer, BufferedImage> art = new ConcurrentHashMap<>();
    private static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");
    private static final Color INK = new Color(42, 25, 11), RED = new Color(126, 21, 13), BLUE = new Color(26, 42, 128), PAPER = new Color(213, 184, 130);
    private String today()
    {
        return LocalDate.now(ZONE).toString();
    }
    public void start()
    {
        serviceHttp = MennicaNetwork.client(http);
        running = true;
        worldReady = false;
        resetOpen();
        skinReady = false;
        displayedFrame = false;
        dailyPending = false;
        skinRetry = 0;
        skinWaitStarted = 0;
        sessionActive = false;
        autoHandled = false;
        sessionEpoch++;
        cofferRefreshAt = 0;
        cofferFailures = 0;
        cofferValue = null;
        cofferUpdatedAt = -1;
        retryAfter = 0;
        skin = new QuestJournalSkin(client);
        eventBus.register(this);
        try
        {
            boardX = Integer.parseInt(settings.getConfiguration("mennica-radio", "boardX"));
            boardY = Integer.parseInt(settings.getConfiguration("mennica-radio", "boardY"));
        } catch (Exception ignored)
        {
        }
        executor = Executors.newSingleThreadScheduledExecutor();
        for (int id:new int[]
        {
            SpriteID.SCROLL_ICON, SpriteID.CloseButtons.PARCHMENT, SpriteID.CloseButtons.PARCHMENT_HOVERED, SpriteID.ScrollbarParchmentV2.UP, SpriteID.ScrollbarParchmentV2.DOWN, SpriteID.ScrollbarParchmentDraggerV2.TOP, SpriteID.ScrollbarParchmentDraggerV2.MIDDLE, SpriteID.ScrollbarParchmentDraggerV2.BOTTOM, SpriteID.ScrollbarParchmentDraggerV2.TRACK
        })
        {
            sprites.getSpriteAsync(id, 0, image ->
            {
                if (image != null)art.put(id, image);
            });
        }
        overlay = new Overlay()
        {
            {
                setPosition(OverlayPosition.DYNAMIC);
                setLayer(OverlayLayer.ABOVE_WIDGETS);
            }
            @Override public Dimension render(Graphics2D g)
            {
                return paintBoard(g);
            }
        };
        overlays.add(overlay);
        mouse = new net.runelite.client.input.MouseAdapter()
        {
            @Override public MouseEvent mousePressed(MouseEvent e)
            {
                synchronized (hits)
                {
                    if (!acceptsInput() || !open || e.getButton() != MouseEvent.BUTTON1)return e;
                    captured = false;
                    if (open && scrollbarThumb.contains(e.getPoint()) && maxScroll>0)
                    {
                        scrollGrab = e.getY()-scrollbarThumb.y;
                        captured = true;
                        e.consume();
                        return e;
                    }
                    for (Map.Entry<Rectangle, Runnable> h:hits.entrySet())if (h.getKey().contains(e.getPoint()))
                    {
                        captured = true;
                        e.consume();
                        h.getValue().run();
                        captured = true; // Consume the remainder of this explicit board click.
                        return e;
                    }
                    if (open && header.contains(e.getPoint()))
                    {
                        dragOffset = new java.awt.Point(e.getX()-frame.x, e.getY()-frame.y);
                        captured = true;
                        e.consume();
                    }
                    else if (open && frame.contains(e.getPoint()))
                    {
                        captured = true;
                        e.consume();
                    }
                }
                return e;
            }
            @Override public MouseEvent mouseDragged(MouseEvent e)
            {
                synchronized (hits)
                {
                if (!acceptsInput()) { clearInput(); return e; }
                if (scrollGrab >= 0)
                {
                    int range = scrollbarTrack.height-scrollbarThumb.height;
                    if (range>0)scrollY = Math.max(0, Math.min(maxScroll, (e.getY()-scrollGrab-scrollbarTrack.y)*maxScroll/range));
                    e.consume();
                } else if (dragOffset != null)
                {
                    boardX = Math.max(0, e.getX()-dragOffset.x);
                    boardY = Math.max(0, e.getY()-dragOffset.y);
                    e.consume();
                } else if (captured)e.consume();
                return e;
                }
            }
            @Override public MouseEvent mouseReleased(MouseEvent e)
            {
                synchronized (hits)
                {
                if (!acceptsInput()) { clearInput(); return e; }
                scrollGrab = -1;
                if (dragOffset != null)
                {
                    dragOffset = null;
                    settings.setConfiguration("mennica-radio", "boardX", boardX);
                    settings.setConfiguration("mennica-radio", "boardY", boardY);
                }
                if (captured)e.consume();
                return e;
                }
            }
            @Override public MouseEvent mouseClicked(MouseEvent e)
            {
                synchronized (hits)
                {
                if (!acceptsInput()) { clearInput(); return e; }
                if (captured)
                {
                    captured = false;
                    e.consume();
                }
                return e;
                }
            }
        };
        wheel = e ->
        {
            synchronized (hits)
            {
                if (acceptsInput() && open && frame.contains(e.getPoint()))
                {
                    scroll(e.getWheelRotation()*42);
                    e.consume();
                }
            }
            return e;
        };
        keys = new net.runelite.client.input.KeyListener()
        {
            public void keyPressed(KeyEvent e)
            {
                if (acceptsInput() && open && e.getKeyCode() == KeyEvent.VK_ESCAPE)
                {
                    close();
                    e.consume();
                }
            }
            public void keyReleased(KeyEvent e)
            {
            }
            public void keyTyped(KeyEvent e)
            {
            }
        };
        mouseManager.registerMouseListener(mouse);
        mouseManager.registerMouseWheelListener(wheel);
        keyManager.registerKeyListener(keys);
        pollTask = executor.scheduleWithFixedDelay(() -> clientThread.invoke(this::poll), 2, 5, TimeUnit.SECONDS);
    }
    static boolean shouldAutoOpen(boolean handled, boolean onceDaily, String day, String lastDay)
    {
        return !handled && (!onceDaily || !day.equals(lastDay));
    }
    static boolean hasBoardContent(boolean showEmpty, int eventCount, String coffer)
    {
        return showEmpty || eventCount>0 || (coffer != null && !coffer.isEmpty());
    }
    /** The welcome interface can be visible even when the game reports LOGGED_IN. */
    private boolean isWorldReady()
    {
        if (client.getGameState() != GameState.LOGGED_IN || client.getLocalPlayer() == null) return false;
        net.runelite.api.widgets.Widget welcome = client.getWidget(net.runelite.api.gameval.InterfaceID.WelcomeScreen.UNIVERSE);
        return welcome == null || welcome.isHidden();
    }

    private boolean acceptsInput()
    {
        return running && worldReady && config.announcementBoardEnabled();
    }

    private void clearInput()
    {
        synchronized (hits)
        {
            hits.clear();
            frame = new Rectangle();
            header = new Rectangle();
            contentArea = new Rectangle();
            scrollbarTrack = new Rectangle();
            scrollbarThumb = new Rectangle();
            scrollGrab = -1;
            dragOffset = null;
            captured = false;
        }
    }

    /** Track login boundaries independently of world hops. */
    private void updateSession()
    {
        GameState state = client.getGameState();
        worldReady = isWorldReady();
        if (!worldReady) clearInput();
        if (state == GameState.LOGIN_SCREEN || state == GameState.LOGIN_SCREEN_AUTHENTICATOR)
        {
            if (sessionActive)
            {
                sessionActive = false;
                autoHandled = false;
                sessionEpoch++;
                retryAfter = 0;
                resetOpen();
            }
        } else if (worldReady && !sessionActive)
        {
            sessionActive = true;
            autoHandled = false;
            sessionEpoch++;
            retryAfter = 0;
        }
    }
    /** Apply auto-open policy and periodically refresh the coffer while open. */
    private void poll()
    {
        if (!running)return;
        updateSession();
        if (!config.announcementBoardEnabled())
        {
            resetOpen();
            return;
        }
        if (!worldReady)return;
        long now = System.currentTimeMillis();
        if (!open && !loading && now >= retryAfter && shouldAutoOpen(autoHandled, config.announcementBoardDaily(), today(), settings.getConfiguration("mennica-radio", "announcementBoardLastDay")))load(false);
        else if (open && !loading)
        {
            PluginNotificationSocket socket=cofferSocket;
            boolean pushed=socket!=null && socket.cofferReady();
            PluginNotificationSocket.CofferSnapshot snapshot=pushed?socket.cofferSnapshot():null;
            if(pushed)applyCoffer(snapshot);
            if(cofferPushActive!=pushed){cofferPushActive=pushed;cofferFailures=0;cofferRefreshAt=pushed&&snapshot!=null?now+900000:0;}
            if(now>=cofferRefreshAt)refreshCoffer(now,pushed);
        }
    }
    private void refreshCoffer(long now,boolean pushed)
        {
            cofferRefreshAt = now+(pushed?900000:15000);
            final long epoch = sessionEpoch;
            executor.execute(() ->
            {
                try
                {
                    PluginNotificationSocket.CofferSnapshot value = fetchCoffer();
                    clientThread.invoke(() ->
                    {
                        if (running && sessionEpoch == epoch) { applyCoffer(value); cofferFailures=0; }
                    });
                } catch (Exception e)
                {
                    clientThread.invoke(() -> {
                        if (running && sessionEpoch == epoch && cofferPushActive == pushed && !pushed) {
                            cofferFailures=Math.min(4,cofferFailures+1);
                            cofferRefreshAt=Math.max(cofferRefreshAt,System.currentTimeMillis()+(15000L << cofferFailures));
                        }
                    });
                    LOG.debug("[Announcement board] Coffer refresh unavailable", e);
                }
            });
    }
    private void resetOpen()
    {
        open = false;
        requestedOpen = false;
        dailyPending = false;
        displayedFrame = false;
        skinWaitStarted = 0;
        clearInput();
    }
    private void close()
    {
        if (open)
        {
            autoHandled = true;
            if (displayedFrame)settings.setConfiguration("mennica-radio", "announcementBoardLastDay", today());
        }
        resetOpen();
    }
    /** Fetch the public balance without sending character information. */
    private PluginNotificationSocket.CofferSnapshot fetchCoffer() throws Exception
    {
        try (Response response = serviceHttp.newCall(MennicaNetwork.request(this).url("https://miednica.site/api/clan-coffer").build()).execute())
        {
            if (!response.isSuccessful() || response.body() == null)throw new java.io.IOException("Coffer HTTP "+response.code());
            JsonObject data = gson.fromJson(response.body().string(), JsonObject.class);
            JsonElement value = data == null?null:data.get("value");
            if (value == null)throw new java.io.IOException("Invalid coffer response");
            JsonElement ts=data.get("updated_at");
            return new PluginNotificationSocket.CofferSnapshot(value.isJsonNull()?null:value.getAsString(),ts==null||ts.isJsonNull()?0:ts.getAsLong());
        }
    }
    /** Fetch calendar and coffer independently; apply only results for the current session. */
    private synchronized void load(boolean manual)
    {
        if (!running || !isWorldReady() || !config.announcementBoardEnabled() || executor == null || executor.isShutdown())return;
        if (manual)
        {
            requestedOpen = true;
            autoHandled = true;
            displayedFrame = false;
            skinWaitStarted = System.currentTimeMillis();
            openedAt = skinWaitStarted;
            open = true;
        }
        if (loading)return;
        loading = true;
        error = "";
        final long epoch = sessionEpoch;
        executor.execute(() ->
        {
            PluginNotificationSocket.CofferSnapshot fetchedCoffer = null;
            boolean cofferOk = false, calendarOk = false;
            java.util.List<JsonObject> result = new ArrayList<>();
            try
            {
                PluginNotificationSocket socket=cofferSocket;
                fetchedCoffer = !manual && socket!=null && socket.cofferReady()?socket.cofferSnapshot():null;
                if(fetchedCoffer==null) fetchedCoffer = fetchCoffer();
                cofferOk = true;
            } catch (Exception e)
            {
                LOG.debug("[Announcement board] Coffer unavailable", e);
            }
            try (Response response = serviceHttp.newCall(MennicaNetwork.request(this).url("https://miednica.site/api/discord/calendar").build()).execute())
            {
                if (!response.isSuccessful() || response.body() == null)throw new java.io.IOException("Calendar HTTP "+response.code());
                JsonArray rows = gson.fromJson(response.body().string(), JsonObject.class).getAsJsonArray("events");
                for (JsonElement e:rows)
                {
                    if (e.isJsonObject())result.add(e.getAsJsonObject());
                }
                result.sort(Comparator.comparing(e -> value(e, "start")));
                calendarOk = true;
            } catch (Exception e)
            {
                LOG.debug("[Announcement board] Calendar unavailable", e);
            }
            final boolean gotCoffer = cofferOk, gotCalendar = calendarOk;
            final PluginNotificationSocket.CofferSnapshot nextCoffer = fetchedCoffer;
            clientThread.invoke(() ->
            {
                loading = false;
                if (!running || !config.announcementBoardEnabled() || sessionEpoch != epoch || !isWorldReady())return;
                if (gotCoffer)
                {
                    applyCoffer(nextCoffer);
                    cofferRefreshAt = System.currentTimeMillis()+15000;
                }
                if (gotCalendar)
                {
                    events = Collections.unmodifiableList(result);
                    page = 0;
                    scrollY = 0;
                    showingList = result.size()>1;
                }
                else
                {
                    events = Collections.emptyList();
                    error = "Nie udalo sie pobrac wydarzen.";
                }
                if (!gotCalendar && !gotCoffer)
                {
                    retryAfter = System.currentTimeMillis()+60000;
                    requestedOpen = false;
                    return;
                }
                boolean show = requestedOpen || (!autoHandled && !manual && hasBoardContent(config.announcementBoardEmpty(), result.size(), cofferValue));
                autoHandled = true;
                if (show)
                {
                    if (!open)
                    {
                        skinWaitStarted = System.currentTimeMillis();
                        displayedFrame = false;
                    }
                    openedAt = System.currentTimeMillis();
                    open = true;
                    dailyPending = true;
                }
                requestedOpen = false;
            });
        });
    }
    // Add a right-click-only plugin action; never consume the native Events action.
    @net.runelite.client.eventbus.Subscribe
    /** Add the plugin's PPM action only when the exact native Events widget is present. */
    public void onMenuOpened(net.runelite.api.events.MenuOpened event)
    {
        if (!running || !config.announcementBoardEnabled()
            || !isWorldReady())
        {
            return;
        }

        MenuEntry[] entries = event.getMenuEntries();
        if (entries == null)
        {
            return;
        }

        for (MenuEntry entry : entries)
        {
            if (entry == null || entry.getParam1() != net.runelite.api.gameval.InterfaceID.ClansInfo.EVENTS)
            {
                continue;
            }

            if (entry.getType() != MenuAction.CC_OP && entry.getType() != MenuAction.CC_OP_LOW_PRIORITY)
            {
                continue;
            }

            client.createMenuEntry(1)
                .setOption("Tablica ogloszen klanu")
                .setType(MenuAction.RUNELITE)
                .onClick(ignored ->
            {
                if (running && config.announcementBoardEnabled()
                        && isWorldReady())
                {
                    load(true);
                }
            });
            return;
        }
    }

    @net.runelite.client.eventbus.Subscribe
    public void onClientTick(net.runelite.api.events.ClientTick event)
    {
        if (!running || skin == null)return;
        updateSession();
        if (!config.announcementBoardEnabled())
        {
            resetOpen();
            return;
        }
        if (!worldReady)return;
        // Warm the cache independently of the announcement HTTP response.
        if (!skinReady && System.currentTimeMillis() >= skinRetry)
        {
            skinRetry = System.currentTimeMillis()+1000;
            skinReady = skin.load();
            if (skinReady)
            {
                for (int id:new int[]
                {
                    skin.closeSprite(), skin.backSprite()
                })if (id >= 0)sprites.getSpriteAsync(id, 0, img ->
                {
                    if (img != null)art.put(id, img);
                });
            }
        }
        if (!open)return;
        net.runelite.api.widgets.Widget actual = client.getWidget(net.runelite.api.gameval.InterfaceID.QuestjournalOverview.CONTAINER);
        net.runelite.api.widgets.Widget old = client.getWidget(net.runelite.api.gameval.InterfaceID.Questjournal.CONTAINER);
        if ((actual != null && !actual.isHidden()) || (old != null && !old.isHidden()))
        {
            close();
            return;
        }
        if (displayedFrame && dailyPending)
        {
            settings.setConfiguration("mennica-radio", "announcementBoardLastDay", today());
            dailyPending = false;
            LOG.info("[Announcement board] First content frame completed; daily display recorded");
        }
    }
    private Rectangle boardBounds()
    {
        Rectangle canvas = new Rectangle(0, 0, Math.max(1, client.getCanvasWidth()), Math.max(1, client.getCanvasHeight()));
        Rectangle viewport = new Rectangle(client.getViewportXOffset(), client.getViewportYOffset(), client.getViewportWidth(), client.getViewportHeight()).intersection(canvas);
        Rectangle area = viewport.width >= 220 && viewport.height >= 220?viewport:canvas;
        int w = Math.min(512, area.width), h = Math.min(334, area.height);
        int x = Math.max(area.x, Math.min(area.x+area.width-w, boardX<0?area.x+(area.width-w)/2:boardX));
        int y = Math.max(area.y, Math.min(area.y+area.height-h, boardY<0?area.y+(area.height-h)/2:boardY));
        return new Rectangle(x, y, w, h);
    }
    private String value(JsonObject e, String key)
    {
        return e.has(key) && !e.get(key).isJsonNull()?e.get(key).getAsString():"";
    }
    private QuestJournalSkin.BitmapFont font(Graphics2D g)
    {
        return skin == null?null:g.getFont().equals(FontManager.getRunescapeBoldFont())?skin.title():skin.body();
    }
    private int width(Graphics2D g, String s)
    {
        QuestJournalSkin.BitmapFont f = font(g);
        return f == null?g.getFontMetrics().stringWidth(s):f.width(s);
    }
    private void label(Graphics2D g, String s, int x, int y, Color color)
    {
        QuestJournalSkin.BitmapFont f = font(g);
        if (f != null)f.draw(g, s, x, y, color);
        else
        {
            g.setColor(color);
            g.drawString(s, x, y);
        }
    }
    private void center(Graphics2D g, String s, int x, int w, int y, Color color)
    {
        label(g, s, x+(w-width(g, s))/2, y, color);
    }
    private void sprite(Graphics2D g, int id, Rectangle r)
    {
        BufferedImage a = art.get(id);
        if (a != null)g.drawImage(a, r.x, r.y, r.width, r.height, null);
    }
    private void textButton(Graphics2D g, String s, Rectangle r, Runnable action)
    {
        g.setColor(new Color(183, 149, 91));
        g.fillRect(r.x, r.y, r.width, r.height);
        g.setColor(new Color(109, 79, 39));
        g.drawRect(r.x, r.y, r.width-1, r.height-1);
        g.setColor(new Color(239, 213, 157));
        g.drawLine(r.x+1, r.y+1, r.x+r.width-2, r.y+1);
        center(g, s, r.x, r.width, r.y+(r.height+g.getFontMetrics().getAscent()-g.getFontMetrics().getDescent())/2, INK);
        hits.put(r, action);
    }
    private void spriteButton(Graphics2D g, int id, String fallback, Rectangle r, Runnable action)
    {
        if (art.containsKey(id))
        {
            sprite(g, id, r);
            hits.put(r, action);
        } else textButton(g, fallback, r, action);
    }
    private java.util.List<String> wrap(Graphics2D g, String s, int width)
    {
        java.util.List<String> lines = new ArrayList<>();
        for (String paragraph:s.replace("\r", "").split("\n", -1))
        {
            String line = "";
            for (String word:paragraph.split("\\s+"))
            {
                if (word.isEmpty())continue;
                if (!line.isEmpty() && width(g, line+" "+word)>width)
                {
                    lines.add(line);
                    line = "";
                }
                while (width(g, word)>width && word.length()>1)
                {
                    int n = word.length()-1;
                    while (n>1 && width(g, word.substring(0, n))>width)n--;
                    if (!line.isEmpty())
                    {
                        lines.add(line);
                        line = "";
                    }
                    lines.add(word.substring(0, n));
                    word = word.substring(n);
                }
                line = line.isEmpty()?word:line+" "+word;
            }
            lines.add(line);
        }
        return lines;
    }
    private void scroll(int delta)
    {
        scrollY = Math.max(0, Math.min(maxScroll, scrollY+delta));
    }
    private void next(int delta)
    {
        page = Math.max(0, Math.min(events.size()-1, page+delta));
        scrollY = 0;
    }
    private void divider(Graphics2D g, int x, int y, int w)
    {
        g.setColor(new Color(89, 70, 43));
        g.drawLine(x, y, x+w, y);
    }
    private void link(Graphics2D g, String text, int x, int w, int y, Runnable action)
    {
        center(g, text, x, w, y, BLUE);
        int tw = width(g, text);
        hits.put(new Rectangle(x+(w-tw)/2-3, y-12, tw+6, 16), action);
    }
    private void drawScrollbar(Graphics2D g, int sx, int sy, int sh, int total)
    {
        int track = Math.max(1, sh-32);
        scrollbarTrack = new Rectangle(sx, sy+16, 16, track);
        sprite(g, SpriteID.ScrollbarParchmentDraggerV2.TRACK, scrollbarTrack);
        spriteButton(g, SpriteID.ScrollbarParchmentV2.UP, "^", new Rectangle(sx, sy, 16, 16), () -> scroll(-48));
        spriteButton(g, SpriteID.ScrollbarParchmentV2.DOWN, "v", new Rectangle(sx, sy+sh-16, 16, 16), () -> scroll(48));
        int thumb = Math.min(track, Math.max(12, track*sh/Math.max(sh, total)));
        int ty = sy+16+(maxScroll == 0?0:(track-thumb)*scrollY/maxScroll);
        scrollbarThumb = new Rectangle(sx, ty, 16, thumb);
        sprite(g, SpriteID.ScrollbarParchmentDraggerV2.MIDDLE, scrollbarThumb);
        int cap = Math.min(5, thumb/2);
        if (cap>0)
        {
            sprite(g, SpriteID.ScrollbarParchmentDraggerV2.TOP, new Rectangle(sx, ty, 16, cap));
            sprite(g, SpriteID.ScrollbarParchmentDraggerV2.BOTTOM, new Rectangle(sx, ty+thumb-cap, 16, cap));
        }
    }
    /** Paint the existing parchment, content, scroll controls and hit regions. */
    private Dimension paintBoard(Graphics2D original)
    {
        synchronized (hits)
        {
            hits.clear();
            scrollbarTrack = new Rectangle();
            scrollbarThumb = new Rectangle();
            frame = new Rectangle();
            header = new Rectangle();
            if (!running || !config.announcementBoardEnabled() || !isWorldReady()) { clearInput(); return null; }
            Graphics2D g = (Graphics2D)original.create();
            try
            {
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.setFont(FontManager.getRunescapeSmallFont());
                if (!open)return null;
                Rectangle r = boardBounds();
                int x = r.x, y = r.y, w = r.width, h = r.height;
                if (w<220 || h<220)return null;
                if (!skinReady || skin == null)
                {
                    frame = new Rectangle();
                    header = new Rectangle();
                    Rectangle notice = new Rectangle(x+12, y+h/2-32, w-24, 72);
                    g.setColor(new Color(28, 25, 20));
                    g.fillRect(notice.x, notice.y, notice.width, notice.height);
                    g.setColor(new Color(167, 133, 76));
                    g.drawRect(notice.x, notice.y, notice.width-1, notice.height-1);
                    g.setColor(Color.WHITE);
                    String message = System.currentTimeMillis()-skinWaitStarted>10000?"Pergamin jeszcze niedostepny. Ponawiam ladowanie.":"Wczytywanie oryginalnego Quest Journal...";
                    g.drawString(message, notice.x+8, notice.y+20);
                    textButton(g, "Zamknij", new Rectangle(x+w/2-45, notice.y+34, 90, 25), this::close);
                    return null;
                }
                if (config.announcementBoardAnimation())g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, (System.currentTimeMillis()-openedAt)/180f))));
                if (!skin.drawGraphic(g, x, y, w, h))return null;
                frame = r;
                header = new Rectangle(x+35, y+12, w-60, 48);
                g.setFont(FontManager.getRunescapeBoldFont());
                int left = x+44, right = x+w-48, innerW = right-left;
                int close = skin.closeSprite() >= 0?skin.closeSprite():SpriteID.CloseButtons.PARCHMENT;
                spriteButton(g, close, "X", new Rectangle(right-10, y+17, 22, 22), this::close);
                java.util.List<JsonObject> rows = events;
                int index = Math.max(0, Math.min(page, rows.size()-1));
                boolean detail = !showingList && !rows.isEmpty();
                if (detail)
                {
                    int back = skin.backSprite();
                    if (back >= 0)spriteButton(g, back, "<", new Rectangle(left, y+18, 22, 22), () ->
                    {
                        showingList = true;
                        scrollY = 0;
                    });
                    else textButton(g, "<", new Rectangle(left, y+18, 22, 22), () ->
                    {
                        showingList = true;
                        scrollY = 0;
                    });
                }
                label(g, detail?"Wydarzenie klanowe":"Tablica ogloszen klanu", left+(detail?31:0), y+33, RED);
                g.setFont(FontManager.getRunescapeFont());
                String coffer = cofferValue;
                String footerLabel = "Kufer klanowy: ";
                java.util.List<String> footerLines = coffer == null?Collections.emptyList():wrap(g, coffer, Math.max(20, innerW-8-width(g, footerLabel)));
                // Keep the footer above the rolled lower edge of the parchment.
                int footerExtra = footerLines.isEmpty()?0:29+16*footerLines.size();
                contentArea = new Rectangle(left+4, y+55, Math.max(10, innerW-24), Math.max(30, h-94-footerExtra));
                int sx = right-8, sy = contentArea.y, sh = contentArea.height;
                int cx = contentArea.x, cw = contentArea.width;
                maxScroll = 0;
                if (loading)center(g, "Pobieranie wydarzen...", cx, cw, y+83, BLUE);
                else if (!error.isEmpty())
                {
                    center(g, error, cx, cw, y+83, RED);
                    link(g, "Ponow", cx, cw, y+106, () -> load(true));
                }
                else if (rows.isEmpty())center(g, "Brak nadchodzacych wydarzen.", cx, cw, y+83, BLUE);
                else if (showingList)
                {
                    int total = 40+rows.size()*38;
                    maxScroll = Math.max(0, total-sh);
                    scroll(0);
                    Graphics2D body = (Graphics2D)g.create();
                    body.clip(contentArea);
                    int yy = sy+15-scrollY;
                    center(body, "Nadchodzace wydarzenia", cx, cw, yy, BLUE);
                    yy += 13;
                    divider(body, cx, yy, cw);
                    yy += 18;
                    for (int i = 0;i<rows.size();i++)
                    {
                        JsonObject e = rows.get(i);
                        String name = value(e, "name");
                        while (width(body, name)>cw-10 && name.length()>1)name = name.substring(0, name.length()-1);
                        center(body, name, cx, cw, yy, RED);
                        center(body, date(e), cx, cw, yy+15, BLUE);
                        Rectangle hit = new Rectangle(cx, yy-12, cw, 31).intersection(contentArea);
                        final int selected = i;
                        if (!hit.isEmpty())hits.put(hit, () ->
                        {
                            page = selected;
                            showingList = false;
                            scrollY = 0;
                        });
                        yy += 38;
                    }
                    body.dispose();
                    drawScrollbar(g, sx, sy, sh, total);
                } else
                {
                    JsonObject e = rows.get(index);
                    java.util.List<String> titles = wrap(g, value(e, "name"), cw-6);
                    java.util.List<String> desc = wrap(g, value(e, "description").isEmpty()?"Brak opisu wydarzenia.":value(e, "description"), cw-6);
                    java.util.List<String> place = wrap(g, value(e, "location"), cw-6);
                    String interested = value(e, "interested");
                    if (interested.isEmpty())interested = "brak danych";
                    int total = titles.size()*16+99+desc.size()*16+(value(e, "location").isEmpty()?0:place.size()*16+17);
                    maxScroll = Math.max(0, total-sh);
                    scroll(0);
                    Graphics2D body = (Graphics2D)g.create();
                    body.clip(contentArea);
                    int yy = sy+13-scrollY;
                    for (String title:titles)
                    {
                        center(body, title, cx, cw, yy, RED);
                        yy += 16;
                    }
                    String url = value(e, "url");
                    if (url.matches("https://discord\\.com/events/[0-9]+/[0-9]+"))
                    {
                        String text = "Zobacz na Discordzie";
                        center(body, text, cx, cw, yy, BLUE);
                        int tw = width(body, text);
                        Rectangle hit = new Rectangle(cx+(cw-tw)/2-3, yy-12, tw+6, 16).intersection(contentArea);
                        if (!hit.isEmpty())hits.put(hit, () -> SwingUtilities.invokeLater(() ->
                        {
                            try
                            {
                                LinkBrowser.browse(url);
                            } catch (Exception ignored)
                            {
                            }
                        }));
                    }
                    yy += 12;
                    divider(body, cx, yy, cw);
                    yy += 18;
                    center(body, "Data:", cx, cw/2, yy, BLUE);
                    center(body, "Zainteresowani:", cx+cw/2, cw/2, yy, BLUE);
                    yy += 17;
                    center(body, date(e), cx, cw/2, yy, RED);
                    center(body, interested, cx+cw/2, cw/2, yy, RED);
                    yy += 13;
                    divider(body, cx, yy, cw);
                    yy += 18;
                    if (!value(e, "location").isEmpty())
                    {
                        center(body, "Miejsce:", cx, cw, yy, BLUE);
                        yy += 17;
                        for (String p:place)
                        {
                            center(body, p, cx, cw, yy, RED);
                            yy += 16;
                        }
                    }
                    center(body, "Opis wydarzenia:", cx, cw, yy, BLUE);
                    yy += 18;
                    for (String line:desc)
                    {
                        center(body, line, cx, cw, yy, RED);
                        yy += 16;
                    }
                    body.dispose();
                    drawScrollbar(g, sx, sy, sh, total);
                }
                if (!footerLines.isEmpty())
                {
                    int footerY = y+h-46-(footerLines.size()-1)*16;
                    divider(g, left+4, footerY-20, Math.max(10, innerW-8));
                    label(g, footerLabel, left+4, footerY, RED);
                    for (int i = 0;i<footerLines.size();i++)label(g, footerLines.get(i), left+4+width(g, footerLabel), footerY+i*16, BLUE);
                }
                if (!loading)displayedFrame = true;
            } finally
            {
                g.dispose();
            }
            return null;
        }
    }
    private String date(JsonObject e)
    {
        String date = value(e, "start");
        try
        {
            return Instant.parse(date).atZone(ZONE).format(DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm"));
        } catch (Exception ignored)
        {
            return date;
        }
    }
    /** Unregister this manager's listeners, overlay and background work. */
    public void stop()
    {
        running = false;
        if (pollTask != null)pollTask.cancel(false);
        MennicaNetwork.cancelCalls(http, this);
        close();
        eventBus.unregister(this);
        if (executor != null)executor.shutdownNow();
        if (overlay != null)overlays.remove(overlay);
        if (mouse != null)mouseManager.unregisterMouseListener(mouse);
        if (wheel != null)mouseManager.unregisterMouseWheelListener(wheel);
        if (keys != null)keyManager.unregisterKeyListener(keys);
    }
}
