package com.mennica.radio;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.ChatMessageType;

/** Parses rare-drop broadcasts after RuneLite Clan chat message sanitization.
 *
 * Pure parsing of supported normal and raid drop formats into player, item, value and source; malformed or unsupported messages produce an empty result.
 */
final class RareDropMessageParser
{
    private static final Pattern COLON_DROP = Pattern.compile(
        "^(.+?) received a drop:\\s*(.+?)\\s*\\(([0-9][0-9,]*) coins\\)(?:\\s+from\\s+(.+?))?\\.?$"
    );
    private static final Pattern LEGACY_DROP = Pattern.compile(
        "^(.+?) received a drop:?\\s+(.+?)\\s+([0-9][0-9,]*) coins(?:\\s+from\\s+(.+?))?\\.?$"
    );
    private static final Pattern RAID_DROP = Pattern.compile(
        "^(.+?) received special loot from a raid:\\s*(.+?)\\s*\\(([0-9][0-9,]*) coins\\)(?:\\s+from\\s+(.+?))?\\.?$"
    );

    private RareDropMessageParser() {}

    static Optional<RareDrop> parseClanDrop(ChatMessageType type, String rawMessage)
    {
        if (type != ChatMessageType.CLAN_MESSAGE || rawMessage == null) return Optional.empty();

        String message = MessageSanitizer.sanitize(rawMessage, type).replaceAll("<[^>]*>", "").trim();
        Matcher matcher = COLON_DROP.matcher(message);
        if (!matcher.matches()) matcher = LEGACY_DROP.matcher(message);
        if (!matcher.matches()) return Optional.empty();

        try
        {
            String playerName = matcher.group(1).trim();
            String itemName = matcher.group(2).trim();
            long value = Long.parseLong(matcher.group(3).replace(",", ""));
            String sourceName = matcher.group(4) == null ? "Unknown source" : matcher.group(4).trim();
            if (playerName.isEmpty() || itemName.isEmpty() || sourceName.isEmpty() || value <= 0L)
                return Optional.empty();
            return Optional.of(new RareDrop(playerName, itemName, value, sourceName));
        }
        catch (NumberFormatException exception)
        {
            return Optional.empty();
        }
    }

    static Optional<RareDrop> parseClanRaidDrop(ChatMessageType type, String rawMessage)
    {
        if (type != ChatMessageType.CLAN_MESSAGE || rawMessage == null) return Optional.empty();
        String message = MessageSanitizer.sanitize(rawMessage, type).replaceAll("<[^>]*>", "").trim();
        Matcher matcher = RAID_DROP.matcher(message);
        if (!matcher.matches()) return Optional.empty();
        try
        {
            String playerName = matcher.group(1).trim();
            String itemName = matcher.group(2).trim();
            long value = Long.parseLong(matcher.group(3).replace(",", ""));
            String sourceName = matcher.group(4) == null ? "Raid" : matcher.group(4).trim();
            if (playerName.isEmpty() || itemName.isEmpty() || value <= 0L) return Optional.empty();
            return Optional.of(new RareDrop(playerName, itemName, value, sourceName));
        }
        catch (NumberFormatException exception)
        {
            return Optional.empty();
        }
    }

    static final class RareDrop
    {
        private final String playerName;
        private final String itemName;
        private final long value;
        private final String sourceName;

        RareDrop(String playerName, String itemName, long value, String sourceName)
        {
            this.playerName = playerName;
            this.itemName = itemName;
            this.value = value;
            this.sourceName = sourceName;
        }
        String getPlayerName() { return playerName; }
        String getItemName() { return itemName; }
        long getValue() { return value; }
        String getSourceName() { return sourceName; }
    }
}
