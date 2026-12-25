package com.mennica.radio;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.clan.ClanID;
import net.runelite.api.clan.ClanMember;
import net.runelite.api.clan.ClanRank;
import net.runelite.api.clan.ClanSettings;
import net.runelite.api.clan.ClanTitle;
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
 * Explicit SYNC action for the paired primary Polska clan's complete roster.
 * Read only ClanSettings (includes offline members), never ClanChannel presence.
 * Client-thread state only; HTTP runs asynchronously and uses its own owner tag.
 */
final class ClanRosterSync
{
    private static final Logger LOG = LoggerFactory.getLogger(ClanRosterSync.class);
    private static final MediaType JSON = MediaType.parse("application/json");
    private static final String CLAN = "Polska";
    private static final int MAX_WAIT_TICKS = 50;
    @Inject private Client client;
    @Inject private MennicaRadioConfig config;
    @Inject private OkHttpClient http;
    private OkHttpClient serviceHttp;
    private boolean running;
    private volatile boolean finished;
    private boolean requested;
    @Inject private net.runelite.client.callback.ClientThread clientThread;
    private int attempts;
    private String previous;
    private String lastProblem = "brak stabilnego odczytu";
    private String sessionToken = "";

    @Inject ClanRosterSync() {}

    void start()
    {
        serviceHttp = MennicaNetwork.client(http);
        running = true;
        sessionToken = "";
        resetLogin();
    }

    void stop()
    {
        running = false;
        cancel();
        resetLogin();
    }

    void cancel()
    {
        MennicaNetwork.cancelCalls(http, this);
    }

    private void resetLogin()
    {
        finished = false;
        requested = false;
        attempts = 0;
        previous = null;
    }

    void onState(GameState state)
    {
        // World hops and LOADING are not new login sessions.
        if (state == GameState.LOGIN_SCREEN || state == GameState.LOGIN_SCREEN_AUTHENTICATOR)
        {
            cancel();
            resetLogin();
        }
    }

    void requestSync(String token)
    {
        if (!running || requested) return;
        if (!config.connectToWebsite() || token == null || !token.matches("[A-Za-z0-9_-]{40,60}")) { report("Najpierw polacz plugin ze strona Mennicy."); return; }
        sessionToken = token;
        resetLogin();
        requested = true;
        report("Synchronizacja klanu: odczyt listy...");
    }

    private void report(String message)
    {
        LOG.info(message);
        clientThread.invoke(() -> client.addChatMessage(net.runelite.api.ChatMessageType.CONSOLE, "", message, null));
    }

    void tick(String token)
    {
        if (!running) return;
        String activeToken = config.connectToWebsite() && token != null ? token : "";
        if (!activeToken.equals(sessionToken))
        {
            cancel();
            resetLogin();
            sessionToken = activeToken;
        }
        if (!requested || finished || !config.connectToWebsite()
            || token == null || !token.matches("[A-Za-z0-9_-]{40,60}")
            || MennicaNetwork.serverBase(config.serverUrl()).isEmpty()
            || client.getGameState() != GameState.LOGGED_IN || client.getLocalPlayer() == null) return;
        // Wait at most 50 game ticks after the prerequisites are met; do not
        // poll the server or keep scanning the roster throughout the session.
        if (++attempts > MAX_WAIT_TICKS)
        {
            finished = true;
            requested = false;
            previous = null;
            report("SYNC: " + lastProblem);
            return;
        }
        String snapshot;
        try
        {
            snapshot = checkedSnapshot(client.getClanSettings(ClanID.CLAN), client.getLocalPlayer().getName());
        }
        catch (RuntimeException unavailable)
        {
            // Clan settings can be temporarily unavailable while the client loads.
            lastProblem = unavailable.getMessage() == null ? unavailable.getClass().getSimpleName() : unavailable.getMessage();
            previous = null;
            return;
        }
        if (snapshot == null || !snapshot.equals(previous))
        {
            previous = snapshot;
            return;
        }
        // Two consecutive identical complete snapshots, one network attempt.
        // No automatic retry: another explicit SYNC action can start a new attempt.
        finished = true;
        previous = null;
        Request request = MennicaNetwork.request(this)
            .url(MennicaNetwork.BASE + "/api/clan/roster")
            .header("Authorization", "Bearer " + token)
            .post(RequestBody.create(JSON, snapshot))
            .build();
        serviceHttp.newCall(request).enqueue(new Callback()
        {
            @Override public void onFailure(Call call, IOException exception)
            {
                clientThread.invoke(() -> { if (!call.isCanceled() && running && token.equals(sessionToken)) { requested = false; report("SYNC: blad polaczenia ze strona."); } });
            }
            @Override public void onResponse(Call call, Response response)
            {
                try (Response closed = response)
                {
                    final int code = closed.code();
                    final boolean ok = closed.isSuccessful();
                    clientThread.invoke(() -> { if (!call.isCanceled() && running && token.equals(sessionToken)) { requested = false; report(ok ? "SYNC: lista klanowiczow zapisana." : "SYNC: serwer odrzucil liste (HTTP " + code + ")."); } });
                }
            }
        });
    }

    static String snapshot(ClanSettings settings, String ownName)
    {
        try { return checkedSnapshot(settings, ownName); } catch (RuntimeException invalid) { return null; }
    }

    private static String checkedSnapshot(ClanSettings settings, String ownName)
    {
        if (settings == null) throw new IllegalStateException("brak ustawien klanu");
        if (!CLAN.equalsIgnoreCase(settings.getName())) throw new IllegalStateException("nieprawidlowy klan");
        if (ownName == null) throw new IllegalStateException("brak nicku gracza");
        List<ClanMember> members = settings.getMembers();
        if (members == null || members.isEmpty() || members.size() > 500) throw new IllegalStateException("nieprawidlowa liczba klanowiczow");
        // Canonical order permits stable comparisons independent of game order.
        Map<String, JsonObject> rows = new TreeMap<>();
        int owners = 0;
        for (ClanMember member : members)
        {
            if (member == null || member.getName() == null || member.getRank() == null) throw new IllegalStateException("brak danych klanowicza, pozycja " + rows.size());
            String name = net.runelite.client.util.Text.removeTags(member.getName()).replaceAll("[\\p{Z}\\s]+", " ").trim();
            // Skip game-generated placeholder names, not real player names.
            if (name.matches("\\[#[A-Za-z0-9]+\\]")) continue;
            if (!name.matches("[A-Za-z0-9 _-]{1,12}") || !name.matches(".*[A-Za-z0-9].*")) throw new IllegalStateException("nieprawidlowy nick, pozycja " + rows.size() + ", dlugosc " + name.length() + ", znaki " + name.codePoints().mapToObj(cp -> String.format("U+%04X", cp)).collect(java.util.stream.Collectors.joining(" ")));
            ClanRank rank = member.getRank();
            ClanTitle title = ClanRank.OWNER.equals(rank) || ClanRank.DEPUTY_OWNER.equals(rank) || ClanRank.ADMINISTRATOR.equals(rank) ? null : settings.titleForRank(rank);
            String rankName = ClanRank.OWNER.equals(rank) ? "Owner" : ClanRank.DEPUTY_OWNER.equals(rank) ? "Deputy Owner"
                : ClanRank.ADMINISTRATOR.equals(rank) ? "Administrator" : title == null ? null : title.getName();
            if (rankName == null || !rankName.trim().matches("[A-Za-z][A-Za-z0-9 '’-]{0,47}")) throw new IllegalStateException("nierozpoznana ranga: " + rank.getRank() + ", pozycja " + rows.size());
            if ("Owner".equalsIgnoreCase(rankName)) owners++;
            JsonObject row = new JsonObject();
            row.addProperty("name", name);
            row.addProperty("rank", rankName.trim());
            if (rows.put(key(name), row) != null) throw new IllegalStateException("powtorzony nick");
        }
        if (owners != 1) throw new IllegalStateException("liczba wlascicieli: " + owners);
        if (!rows.containsKey(key(ownName))) throw new IllegalStateException("brak wlasnego nicku na liscie");
        JsonArray array = new JsonArray();
        rows.values().forEach(array::add);
        JsonObject body = new JsonObject();
        body.add("members", array);
        return body.toString();
    }

    private static String key(String name)
    {
        return name.replace('_', ' ').replace('\u00a0', ' ').trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
