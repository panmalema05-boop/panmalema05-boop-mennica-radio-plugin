package com.mennica.radio;

import java.util.Optional;
import net.runelite.api.ChatMessageType;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RareDropMessageParserTest
{
    @Test
    public void parsesDropWithSourceAndDynamicPlayerName()
    {
        Optional<RareDropMessageParser.RareDrop> result = RareDropMessageParser.parseClanDrop(
            ChatMessageType.CLAN_MESSAGE,
            "DebowyJacek received a drop: Hallowfell (1,746,417 coins) from Mad Angel.");
        assertTrue(result.isPresent());
        assertEquals("DebowyJacek", result.get().getPlayerName());
        assertEquals("Hallowfell", result.get().getItemName());
        assertEquals(1746417L, result.get().getValue());
        assertEquals("Mad Angel", result.get().getSourceName());
    }

    @Test
    public void parsesDropWithoutSourceAndWithStackCount()
    {
        Optional<RareDropMessageParser.RareDrop> result = RareDropMessageParser.parseClanDrop(
            ChatMessageType.CLAN_MESSAGE, "KAROL received a drop: 8 x Coins (8 coins).");
        assertTrue(result.isPresent());
        assertEquals("KAROL", result.get().getPlayerName());
        assertEquals("8 x Coins", result.get().getItemName());
        assertEquals(8L, result.get().getValue());
        assertEquals("Unknown source", result.get().getSourceName());
    }

    @Test
    public void parsesDropWithoutSourceAndAnyPlayerNick()
    {
        Optional<RareDropMessageParser.RareDrop> result = RareDropMessageParser.parseClanDrop(
            ChatMessageType.CLAN_MESSAGE, "Any_Player received a drop: Bones (45 coins).");
        assertTrue(result.isPresent());
        assertEquals("Any_Player", result.get().getPlayerName());
        assertEquals("Bones", result.get().getItemName());
        assertEquals(45L, result.get().getValue());
    }

    @Test
    public void parsesRaidDropWithItemAndValue()
    {
        Optional<RareDropMessageParser.RareDrop> result = RareDropMessageParser.parseClanRaidDrop(
            ChatMessageType.CLAN_MESSAGE,
            "DebowyJacek received special loot from a raid: Twisted bow (1,234,567 coins).");
        assertTrue(result.isPresent());
        assertEquals("DebowyJacek", result.get().getPlayerName());
        assertEquals("Twisted bow", result.get().getItemName());
        assertEquals(1234567L, result.get().getValue());
        assertEquals("Raid", result.get().getSourceName());
    }

    @Test
    public void parsesLegacyDropFormat()
    {
        Optional<RareDropMessageParser.RareDrop> result = RareDropMessageParser.parseClanDrop(
            ChatMessageType.CLAN_MESSAGE,
            "DebowyJacek received a drop Hallowfell 1,746,417 coins from Mad Angel.");
        assertTrue(result.isPresent());
        assertEquals("Hallowfell", result.get().getItemName());
        assertEquals(1746417L, result.get().getValue());
    }

    @Test
    public void resolvesClanMessageVariablesBeforeParsing()
    {
        String raw = "Alice received a drop: <str_item_0=Hallowfell><str_item_0> "
            + "(<int_value_0=1746417:spacer><int_value_0> coins) from Mad Angel.";
        Optional<RareDropMessageParser.RareDrop> result =
            RareDropMessageParser.parseClanDrop(ChatMessageType.CLAN_MESSAGE, raw);
        assertTrue(result.isPresent());
        assertEquals("Hallowfell", result.get().getItemName());
        assertEquals(1746417L, result.get().getValue());
        assertEquals("Mad Angel", result.get().getSourceName());
    }

    @Test
    public void rejectsNonClanMessageTypes()
    {
        String message = "KAROL received a drop: Bones (45 coins).";
        assertFalse(RareDropMessageParser.parseClanDrop(ChatMessageType.CLAN_GUEST_MESSAGE, message).isPresent());
        assertFalse(RareDropMessageParser.parseClanDrop(ChatMessageType.CLAN_CHAT, message).isPresent());
        assertFalse(RareDropMessageParser.parseClanDrop(ChatMessageType.GAMEMESSAGE, message).isPresent());
    }
}
