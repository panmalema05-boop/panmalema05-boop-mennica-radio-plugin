package com.mennica.radio;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.Range;
import net.runelite.client.config.ConfigSection;

/**
 * User-visible settings and internal pairing state. Keep existing key names stable across releases; new data-export features require clear disclosure. Secret keys are not UI settings.
 */
@ConfigGroup("mennica-radio")
public interface MennicaRadioConfig extends Config
{
    @ConfigSection(
        name = "Radio settings",
        description = "Main MENNICA Radio settings.",
        position = 0
        )
    String radioSettings = "radioSettings";

    @ConfigSection(
        name = "Chat channels",
        description = "Choose where MENNICA Radio announcements are displayed.",
        position = 1
        )
    String chatChannels = "chatChannels";

    @ConfigSection(
        name = "Drop share settings",
        description = "Configure Clan drop detection and screenshot sharing.",
        position = 2
        )
    String dropShareSettings = "dropShareSettings";

    @ConfigItem(
        keyName = "enabled",
        name = "Wlacz powiadomienia radiowe",
        description = "Pozwala wyswietlac powiadomienia radiowe Mennicy.",
        warning = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers",
        section = radioSettings,
        position = 0
        )
    default boolean enabled()
    {
        return true;
    }

    @ConfigItem(
        keyName = "trackProgressOverlayEnabled",
        name = "Pokazuj pasek postepu na zywo",
        description = "Fill the current track title with color according to live playback progress in the RuneLite overlay.",
        section = radioSettings,
        position = 5
        )
    default boolean trackProgressOverlayEnabled()
    {
        return true;
    }

    @ConfigItem(
        keyName = "discordAnnouncementsEnabled",
        name = "Powiadomienia z Discorda",
        description = "Wyswietla powiadomienia na czacie prywatnym i klanowym po opublikowaniu ogloszenia na Discordzie.",
        section = radioSettings,
        position = 4
        )
    default boolean discordAnnouncementsEnabled()
    {
        return true;
    }

    @ConfigItem(
        keyName = "trackTitleAnnouncementsEnabled",
        name = "Pokazuj tytul aktualnego utworu",
        description = "Show the current track title in the overlay and announce it in Clan chat when the song changes.",
        section = radioSettings,
        position = 3
        )
    default boolean trackTitleAnnouncementsEnabled()
    {
        return true;
    }

    @ConfigItem(
        keyName = "listenerCountAnnouncementsEnabled",
        name = "Informuj o liczbie sluchaczy",
        description = "Send a Clan chat message whenever another listener joins MENNICA Radio.",
        section = radioSettings,
        position = 2
        )
    default boolean listenerCountAnnouncementsEnabled()
    {
        return true;
    }

    enum TrackOverlayFontSize
    {
        Malenka, Wienksza, Niedurza, Durza
    }
    enum TrackOverlayFontFamily
    {
        SansSerif, Serif, Monospaced, Dialog, RuneScape
    }
    enum TrackOverlayProgressColor
    {
        Zolty, Zielony, Niebieski, Kolorowy
    }

    @ConfigItem(keyName = "trackOverlaySkipEnabled", name = "Pokazuj przycisk skip",
        description = "Show or hide the SKIP button in the overlay.", section = radioSettings, position = 7)
    default boolean trackOverlaySkipEnabled()
    {
        return true;
    }

    @ConfigItem(keyName = "skipCountEnabled", name = "Pokazuj licznik skip",
        description = "Show the current SKIP vote count in the overlay and in the current-track Clan chat message.",
        section = radioSettings, position = 8)
    default boolean skipCountEnabled()
    {
        return true;
    }

    @ConfigItem(keyName = "trackOverlayFontSize", name = "Wielkosc czcionki",
        description = "Choose the current track title font size independently of the overlay height.",
        section = radioSettings, position = 9)
    default TrackOverlayFontSize trackOverlayFontSize()
    {
        return TrackOverlayFontSize.Durza;
    }

    @ConfigItem(keyName = "trackOverlayFontFamily", name = "Kroj czcionki",
        description = "Choose the font family used for the current track title.",
        section = radioSettings, position = 10)
    default TrackOverlayFontFamily trackOverlayFontFamily()
    {
        return TrackOverlayFontFamily.SansSerif;
    }

    @ConfigItem(keyName = "trackOverlayProgressColor", name = "Kolor wypelnienia",
        description = "Choose the live playback progress fill color for the current track title.",
        section = radioSettings, position = 11)
    default TrackOverlayProgressColor trackOverlayProgressColor()
    {
        return TrackOverlayProgressColor.Zielony;
    }

    @ConfigItem(
        keyName = "clanAchievementsEnabled",
        name = "Wysylaj osiagniecia klanu",
        description = "Publish selected Clan Chat system messages about drops, raid drops, pets and collection logs of members of the configured clan. No ordinary chat messages are sent.",
        warning = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers. It also submits your character name, clan members' selected system achievement messages, names, items, values, timestamps and pairing token. Achievements may be published on the website and Discord.",
        section = dropShareSettings,
        position = 0
        )
    default boolean clanAchievementsEnabled()
    {
        return false;
    }

    @ConfigItem(keyName = "rareDropDiagnosticsEnabled", name = "Pokazuj diagnostyke dropow", description = "Developer diagnostic panel: injects simulated local Clan Chat system events through the real achievement pipeline. If reporting is enabled, test achievements may appear on the website and Discord.", section = dropShareSettings, position = 4)
    default boolean rareDropDiagnosticsEnabled()
    {
        return true;
    }

    @ConfigItem(keyName = "achievementClanName", name = "Nazwa klanu", description = "Enter the exact in-game clan name whose system achievements you want to report. Empty means no reporting.", section = dropShareSettings, position = 3)
    default String achievementClanName()
    {
        return "Polska";
    }

    @ConfigItem(
        keyName = "dropShareButtonEnabled",
        name = "Przycisk wyslij drop",
        description = "Enable manual screenshot sharing for your own reported drop. The screenshot may be published on the website and Discord.",
        warning = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers. Clicking Share uploads a screenshot, which may contain chat and other visible information.",
        section = dropShareSettings,
        position = 1
        )
    default boolean dropShareButtonEnabled()
    {
        return false;
    }

    @Range(min = 10, max = 120)
    @ConfigItem(
        keyName = "dropShareDurationSeconds",
        name = "Czas wyswietlania Share (sekundy)",
        description = "How long the temporary Share button remains visible after an eligible drop.",
        section = dropShareSettings,
        position = 2
        )
    default int dropShareDurationSeconds()
    {
        return 60;
    }

    @ConfigItem(
        keyName = "connectToWebsite",
        name = "Polacz ze strona Mennicy",
        description = "Zaznacz, aby polaczyc RuneLite ze strona Mennicy bez wlaczania radia. Odznacz, aby rozlaczyc i odblokowac nick na stronie.",
        warning = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers. It sends your character name, a pairing code and token hash to link your browser. Your game name will be used to sign radio requests. While connected, supported boss kills automatically send your game name, boss, kill count and event time to Mennica for the Boss Week contest. Every active pairing also sends the complete Polska clan roster (names and rank titles only) after pairing and once per login; the website may publish these.",
        section = radioSettings,
        position = 13
        )
    default boolean connectToWebsite()
    {
        return false;
    }

    @ConfigItem(keyName = "skipPairingToken", name = "Pairing token", description = "Internal pairing secret", hidden = true, secret = true)
    default String skipPairingToken()
    {
        return "";
    }
    @ConfigItem(keyName = "pendingPairSecret", name = "Pending pairing token", description = "Internal pending pairing secret", hidden = true, secret = true)
    default String pendingPairSecret()
    {
        return "";
    }
    @ConfigItem(keyName = "revocationTokens", name = "Pending revocations", description = "Internal revocation secrets", hidden = true, secret = true)
    default String revocationTokens()
    {
        return "";
    }

    @ConfigItem(
        keyName = "serverUrl",
        name = "MENNICA website URL",
        description = "Set https://miednica.site to enable radio communication. Other hosts are not supported.",
        section = radioSettings,
        position = 1
        )
    default String serverUrl()
    {
        return "";
    }

    @ConfigItem(
        keyName = "publicChatEnabled",
        name = "Public chat",
        description = "Show MENNICA Radio announcements in Public chat.",
        section = chatChannels,
        position = 0
        )
    default boolean publicChatEnabled()
    {
        return true;
    }

    @ConfigItem(
        keyName = "privateChatEnabled",
        name = "Private chat",
        description = "Show MENNICA Radio announcements in Private chat.",
        section = chatChannels,
        position = 1
        )
    default boolean privateChatEnabled()
    {
        return true;
    }

    @ConfigItem(
        keyName = "clanChatEnabled",
        name = "Clan chat",
        description = "Show MENNICA Radio announcements in Clan chat.",
        section = chatChannels,
        position = 2
        )
    default boolean clanChatEnabled()
    {
        return true;
    }
    @ConfigSection(name = "Party Finder", description = "Party Finder settings", position = 3)
    String partyFinderSettings = "partyFinderSettings";
    @ConfigItem(keyName = "partyFinderEnabled", name = "Wlacz Party Finder", description = "Sends your character name when creating/joining, the organizer world during voluntary recruitment (hidden in PvP worlds), session token and activity to miednica.site.", warning = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers. It also submits your character name, organizer world during recruitment, session token and party activity.", section = partyFinderSettings, position = 0)
    default boolean partyFinderEnabled()
    {
        return false;
    }
    @ConfigItem(keyName = "partyFinderNotifications", name = "Pokazuj powiadomienia", description = "Pokazuje lokalne wiadomosci rekrutacyjne Party Findera na Clan Chat.", section = partyFinderSettings, position = 1)
    default boolean partyFinderNotifications()
    {
        return true;
    }
    @Range(min = 5, max = 3600)
    @ConfigItem(keyName = "partyFinderReminderSeconds", name = "Przypomnienia (sekundy)", description = "Local clan chat reminder interval.", section = partyFinderSettings, position = 2)
    default int partyFinderReminderSeconds()
    {
        return 20;
    }

    @ConfigSection(name = "Clan Chat - filtrowanie", description = "Lokalne filtrowanie wiadomosci klanowych po nicku.", position = 4)
    String clanChatFilterSettings = "clanChatFilterSettings";

    @ConfigItem(keyName = "clanNickFilterEnabled", name = "Wlacz filtrowanie po nicku", description = "Dodaje opcje Filtruj do menu graczy na czacie klanowym.", section = clanChatFilterSettings, position = 0)
    default boolean clanNickFilterEnabled()
    {
        return true;
    }
    @ConfigItem(keyName = "clanNickFilterRemember", name = "Zapamietaj filtr po logoucie", description = "Zachowuje wybrane nicki w profilu RuneLite pomiedzy sesjami.", section = clanChatFilterSettings, position = 1)
    default boolean clanNickFilterRemember()
    {
        return false;
    }
    @ConfigItem(keyName = "clanNickFilterOwn", name = "Pokazuj wlasne wiadomosci", description = "Pokazuje wlasne wiadomosci rowniez podczas aktywnego filtra.", section = clanChatFilterSettings, position = 2)
    default boolean clanNickFilterOwn()
    {
        return true;
    }
    @ConfigItem(keyName = "clanNickFilterSystem", name = "Pokazuj wiadomosci systemowe", description = "Pokazuje komunikaty systemowe klanu podczas aktywnego filtra.", section = clanChatFilterSettings, position = 3)
    default boolean clanNickFilterSystem()
    {
        return false;
    }
    @ConfigItem(keyName = "clanNickFilterRoster", name = "Filtrowanie z listy klanowiczow", description = "Pozwala dodawac i usuwac nicki przez PPM na liscie czlonkow klanu.", section = clanChatFilterSettings, position = 4)
    default boolean clanNickFilterRoster()
    {
        return true;
    }

    @ConfigSection(name = "Tablica ogloszen", description = "Ustawienia tablicy wydarzen klanowych", position = 90)
    String announcementBoardSettings = "announcementBoardSettings";
    @ConfigItem(keyName = "announcementBoardEnabled", name = "Wlacz tablice ogloszen", description = "Fetches public Mennica clan events and coffer balance from miednica.site.", warning = "This feature submits your IP address to a 3rd-party server not controlled or verified by RuneLite developers", section = announcementBoardSettings, position = 0)
    default boolean announcementBoardEnabled()
    {
        return false;
    }
    @ConfigItem(keyName = "announcementBoardOnceDaily", name = "Pokazuj tylko raz dziennie", description = "Domyslnie tablica otwiera sie przy kazdym logowaniu; wlacz, aby ograniczyc ja do jednego wyswietlenia dziennie", section = announcementBoardSettings, position = 1)
    default boolean announcementBoardDaily()
    {
        return false;
    }
    @ConfigItem(keyName = "announcementBoardAnimation", name = "Animacja pojawiania", description = "Animacja pojawiania", section = announcementBoardSettings, position = 7)
    default boolean announcementBoardAnimation()
    {
        return true;
    }
    @ConfigItem(keyName = "announcementBoardEmpty", name = "Pokaz tablice bez wydarzen", description = "Pokaz tablice bez wydarzen", section = announcementBoardSettings, position = 8)
    default boolean announcementBoardEmpty()
    {
        return true;
    }

}
