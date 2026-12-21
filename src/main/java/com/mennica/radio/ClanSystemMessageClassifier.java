package com.mennica.radio;

/**
 * Mirrors the system-message phrase checks used by Clan Chat Webhook.
 * Classification is performed only for CLAN_MESSAGE events by the caller.
 *
 * Pure classification of system-message patterns. Does not read client state or perform network I/O; used to distinguish supported achievements from ordinary chat and other system messages.
 */
final class ClanSystemMessageClassifier
{
    enum SystemMessageType
    {
        NORMAL, DROP, RAID_DROP, PET_DROP, PERSONAL_BEST, COLLECTION_LOG,
        QUESTS, PVP, ATTENDANCE, LEVEL_UP, COMBAT_ACHIEVEMENTS,
        CLUE_DROP, DIARY, LOGIN, UNKNOWN
    }

    private ClanSystemMessageClassifier() {}

    static SystemMessageType classify(String message)
    {
        if (message == null || message.isEmpty()) return SystemMessageType.NORMAL;
        if (message.contains("received a drop:")) return SystemMessageType.DROP;
        if (message.contains("received special loot from a raid:")) return SystemMessageType.RAID_DROP;
        if (message.contains("has completed a quest:")) return SystemMessageType.QUESTS;
        if (message.contains("received a new collection log item:")) return SystemMessageType.COLLECTION_LOG;
        if (message.contains("personal best:")) return SystemMessageType.PERSONAL_BEST;
        if (message.contains("To talk in your clan's channel, start each line of chat with"))
            return SystemMessageType.LOGIN;
        if (message.contains("has defeated") || message.contains("has been defeated by"))
            return SystemMessageType.PVP;
        if (message.contains("has a funny feeling like") || message.contains("received a pet:")
            || message.contains("has a pet:") || message.contains("backpack:")
            || message.contains("something special:"))
            return SystemMessageType.PET_DROP;
        if ((message.contains("has reached") && (message.contains("level") || message.contains("XP")))
            || message.contains("has reached a total level of")) return SystemMessageType.LEVEL_UP;
        if (message.contains("tier of rewards from Combat Achievements!")
            || (message.contains("has completed") && message.contains("combat task")))
            return SystemMessageType.COMBAT_ACHIEVEMENTS;
        if (message.contains("received a clue item:")) return SystemMessageType.CLUE_DROP;
        if (message.contains("has left.") || message.contains("has been invited into the clan by")
            || message.contains("has joined.")) return SystemMessageType.ATTENDANCE;
        if (message.contains("has completed the") && message.contains("diary."))
            return SystemMessageType.DIARY;
        return SystemMessageType.UNKNOWN;
    }
}
