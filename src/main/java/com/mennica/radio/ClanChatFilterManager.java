package com.mennica.radio;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import javax.inject.Inject;
import net.runelite.api.*;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuOpened;
import net.runelite.api.events.ScriptCallbackEvent;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.ui.overlay.*;
import net.runelite.client.util.Text;

/** Local, temporary allow-list for the player's own Clan Chat. No message is deleted.
 *
 * Local Clan Chat visibility filter. Maintains a normalized name selection, optional saved configuration and a clear control. The chatFilterCheck callback changes visibility, not outgoing messages; no network calls.
 */
public class ClanChatFilterManager
{
    @Inject private Client client;
    @Inject private ClientThread clientThread;
    @Inject private EventBus eventBus;
    @Inject private MouseManager mouseManager;
    @Inject private OverlayManager overlays;
    @Inject private MennicaRadioConfig config;
    @Inject private ConfigManager settings;
    private static final String GROUP = "mennica-radio", SAVED = "clanNickFilterSavedNames";
    // Access the selection only on the client thread. Rendering and mouse input
    // use an immutable snapshot of the button state.
    private final Set<String> selected = new LinkedHashSet<>();
    private volatile boolean active;
    private volatile Rectangle button = new Rectangle();
    private Overlay overlay;
    private MouseAdapter mouse;
    private volatile boolean running;
    private static String key(String name)
    {
        return name == null?"":Text.removeTags(name).replace('\u00a0', ' ').trim().toLowerCase(Locale.ROOT);
    }
    public void start()
    {
        if (running)return;
        running = true;
        eventBus.register(this);
        overlay = new Overlay()
        {
            {
                setPosition(OverlayPosition.ABOVE_CHATBOX_RIGHT);
                setLayer(OverlayLayer.ABOVE_WIDGETS);
            }
            @Override public Dimension render(Graphics2D original)
            {
                if (!active || client.getGameState() != GameState.LOGGED_IN)
                {
                    button = new Rectangle();
                    return null;
                }
                Graphics2D g = (Graphics2D)original.create();
                try
                {
                    String label = "Wylacz filtrowanie";
                    FontMetrics fm = g.getFontMetrics();
                    int w = fm.stringWidth(label)+12, h = Math.max(18, fm.getHeight()+6);
                    g.setColor(new Color(0, 0, 0, 125));
                    g.fillRoundRect(0, 0, w, h, 4, 4);
                    g.setColor(Color.WHITE);
                    g.drawRoundRect(0, 0, w-1, h-1, 4, 4);
                    g.drawString(label, 6, (h-fm.getHeight())/2+fm.getAscent());
                    Rectangle b = getBounds();
                    button = new Rectangle(b.x, b.y, w, h);
                    return new Dimension(w, h);
                } finally
                {
                    g.dispose();
                }
            }
        };
        overlays.add(overlay);
        mouse = new MouseAdapter()
        {
            private boolean pressed, consumeClick;
            @Override public MouseEvent mousePressed(MouseEvent e)
            {
                consumeClick = false;
                pressed = e.getButton() == MouseEvent.BUTTON1 && active && button.contains(e.getPoint());
                if (pressed)e.consume();
                return e;
            }
            @Override public MouseEvent mouseReleased(MouseEvent e)
            {
                if (pressed)
                {
                    pressed = false;
                    consumeClick = true;
                    e.consume();
                    if (active && button.contains(e.getPoint()))clientThread.invoke(() -> clear(true));
                }
                return e;
            }
            @Override public MouseEvent mouseClicked(MouseEvent e)
            {
                if (consumeClick)
                {
                    consumeClick = false;
                    e.consume();
                }
                return e;
            }
        };
        mouseManager.registerMouseListener(mouse);
        clientThread.invoke(() ->
        {
            if (running)restore();
        });
    }
    public void stop()
    {
        if (!running)return;
        running = false;
        eventBus.unregister(this);
        if (overlay != null)overlays.remove(overlay);
        if (mouse != null)mouseManager.unregisterMouseListener(mouse);
        clientThread.invoke(() ->
        {
            // Plugin shutdown must not erase a remembered selection.
            selected.clear();
            active = false;
            button = new Rectangle();
            refreshChat();
        });
    }
    private void refreshChat()
    {
        if (client.getGameState() == GameState.LOGGED_IN)client.refreshChat();
    }
    /** Persist selected names only when the remember setting is enabled. */
    private void save()
    {
        if (config.clanNickFilterEnabled() && config.clanNickFilterRemember() && !selected.isEmpty())
            settings.setConfiguration(GROUP, SAVED, String.join("\n", selected));
        else settings.unsetConfiguration(GROUP, SAVED);
    }
    /** Restore the saved local selection and refresh chat visibility. */
    private void restore()
    {
        selected.clear();
        if (config.clanNickFilterEnabled() && config.clanNickFilterRemember())
        {
            String saved = settings.getConfiguration(GROUP, SAVED);
            if (saved != null)for (String line:saved.split("\n"))
            {
                String name = key(line);
                if (!name.isEmpty())selected.add(name);
            }
        } else settings.unsetConfiguration(GROUP, SAVED);
        active = config.clanNickFilterEnabled() && !selected.isEmpty();
        refreshChat();
    }
    private void clear(boolean refresh)
    {
        selected.clear();
        active = false;
        button = new Rectangle();
        save();
        if (refresh)refreshChat();
    }
    @Subscribe public void onConfigChanged(ConfigChanged event)
    {
        if (!running || !GROUP.equals(event.getGroup()) || !event.getKey().startsWith("clanNickFilter") || SAVED.equals(event.getKey()))return;
        clientThread.invoke(() ->
        {
            if (!running)return;
            if (!config.clanNickFilterEnabled())
            {
                clear(true);
                return;
            }
            if ("clanNickFilterRemember".equals(event.getKey()))save();
            active = !selected.isEmpty();
            refreshChat();
        });
    }
    @Subscribe public void onGameStateChanged(GameStateChanged event)
    {
        if (!running)return;
        if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.LOGIN_SCREEN_AUTHENTICATOR)
        {
            if (!config.clanNickFilterRemember() || !config.clanNickFilterEnabled())clear(false);
            button = new Rectangle();
        } else if (event.getGameState() == GameState.LOGGED_IN && active)refreshChat();
    }
    private void toggle(String name, boolean remove)
    {
        if (!running || !config.clanNickFilterEnabled() || name.isEmpty())return;
        boolean changed = remove?selected.remove(name):selected.add(name);
        if (changed)
        {
            active = !selected.isEmpty();
            if (!active)button = new Rectangle();
            save();
            refreshChat();
        }
    }
    // Clan roster remains accessible after the first filter hides other
    // speakers, so a user can add more people without resetting the filter.
    @Subscribe public void onMenuOpened(MenuOpened event)
    {
        if (!running || !config.clanNickFilterEnabled() || client.getGameState() != GameState.LOGGED_IN)return;
        MenuEntry[] entries = event.getMenuEntries();
        if (entries == null)return;
        for (MenuEntry entry:entries)
        {
            if (entry == null || entry.getType() == MenuAction.RUNELITE)continue;
            String name = key(entry.getTarget());
            if (name.isEmpty())continue;
            int id = entry.getParam1();
            boolean roster = config.clanNickFilterRoster() && id == InterfaceID.ClansSidepanel.PLAYERLIST;
            boolean chat = false;
            if ("Report".equals(entry.getOption()) && WidgetUtil.componentToInterface(id) == InterfaceID.CHATBOX)
            {
                Widget sender = client.getWidget(id);
                if (sender != null && sender.getParent() != null && sender.getParent().getId() == InterfaceID.Chatbox.SCROLLAREA)
                {
                    int row = WidgetUtil.componentToId(id)-WidgetUtil.componentToId(InterfaceID.Chatbox.LINE0);
                    if (row >= 0)
                    {
                        Widget clan = sender.getParent().getChild(row*4+2);
                        Widget message = sender.getParent().getChild(row*4+1);
                        if (clan != null && !clan.isHidden() && message != null)
                        {
                            // Confirm a matching own-clan message, excluding public
                            // and guest-chat rows from the context menu.
                            ChatLineBuffer history = client.getChatLineMap().get(ChatMessageType.CLAN_CHAT.getType());
                            if (history != null)for (MessageNode node:history.getLines())
                            {
                                if (node != null && name.equals(key(node.getName())))
                                {
                                    chat = true;
                                    break;
                                }
                            }
                        }
                    }
                }
            }
            if (!roster && !chat)continue;
            final String chosen = name;
            final boolean remove = selected.contains(chosen);
            client.createMenuEntry(1).setOption(remove?"Usun z filtra":"Filtruj").setTarget(entry.getTarget())
                .setType(MenuAction.RUNELITE).onClick(e -> toggle(chosen, remove));
            return;
        }
    }
    // RuneLite's native chat rendering hook. Set only the display decision,
    // leaving the message node and original chat buffer untouched.
    /** Apply the local filter at the chat visibility callback; preserve ordinary chat history. */
    @Subscribe(priority = -10)
    public void onScriptCallbackEvent(ScriptCallbackEvent event)
    {
        if (!active || !config.clanNickFilterEnabled() || !"chatFilterCheck".equals(event.getEventName()))return;
        int size = client.getIntStackSize();
        if (size<3)return;
        int[] stack = client.getIntStack();
        ChatMessageType type = ChatMessageType.of(stack[size-2]);
        if (type != ChatMessageType.CLAN_CHAT && type != ChatMessageType.CLAN_MESSAGE)return;
        if (type == ChatMessageType.CLAN_MESSAGE)
        {
            if (!config.clanNickFilterSystem())stack[size-3] = 0;
            return;
        }
        MessageNode node = client.getMessages().get(stack[size-1]);
        if (node == null)return;
        String sender = key(node.getName());
        Player local = client.getLocalPlayer();
        if (config.clanNickFilterOwn() && local != null && sender.equals(key(local.getName())))return;
        if (!selected.contains(sender))stack[size-3] = 0;
    }
}
