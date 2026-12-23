package com.mennica.radio;

/** Pure demand rules: no HTTP feed when its results have no enabled consumer. */
final class RadioPollingDemand
{
    private RadioPollingDemand() {}

    static boolean radioEvents(boolean publicChat, boolean privateChat, boolean clanChat)
    {
        return publicChat || privateChat || clanChat;
    }

    static boolean privateOrClan(boolean privateChat, boolean clanChat)
    {
        return privateChat || clanChat;
    }

    static boolean currentTrack(boolean title, boolean clanChat, boolean activePaired,
                                boolean skipControl, boolean skipCount)
    {
        return (title && (clanChat || activePaired))
            || (activePaired && (skipControl || skipCount));
    }

    static boolean coalesceStatus(boolean fast, boolean emptyQueue, boolean trackDue, boolean skipDue)
    {
        return (fast || emptyQueue) && (trackDue || skipDue);
    }

    static boolean coalesceTrack(boolean fast, boolean emptyQueue, boolean statusDue, boolean skipDue)
    {
        return (!emptyQueue || !fast) && (statusDue || skipDue);
    }

    static boolean fastPairingStatus(boolean activePaired, boolean trackNeeded, boolean knownTrack)
    {
        return activePaired && trackNeeded && knownTrack;
    }
}
