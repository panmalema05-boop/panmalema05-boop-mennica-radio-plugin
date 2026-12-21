package com.mennica.radio;

import java.util.concurrent.TimeUnit;

/** Executor-owned cadence for the existing 30-second Party Finder lease. */
final class PartyFinderPolling
{
    private long lastAttempt = Long.MIN_VALUE;
    private boolean lastOwned;
    private int lastWorld;

    static int intervalSeconds(boolean visible, boolean participating, boolean notifications, int reminderSeconds)
    {
        if (visible) return 5;
        if (participating) return 10; // Two further attempts within the 30s owner lease.
        if (!notifications) return 0;
        // Prefer a divisor of the requested reminder interval, so local
        // reminder timing does not drift solely because of slower polling.
        int reminder = Math.max(5, reminderSeconds);
        for (int seconds = Math.min(15, reminder); seconds >= 5; seconds--)
            if (reminder % seconds == 0) return seconds;
        return 5;
    }

    void reset()
    {
        lastAttempt = Long.MIN_VALUE;
        lastOwned = false;
        lastWorld = 0;
    }

    boolean isDue(long now, int interval, boolean owned, int world)
    {
        if (interval <= 0)
        {
            reset();
            return false;
        }
        // World changes, including 0 for privacy-restricted worlds, must
        // not wait for the slow background cadence.
        return lastAttempt == Long.MIN_VALUE
            || (owned && (!lastOwned || world != lastWorld))
            || now - lastAttempt >= TimeUnit.SECONDS.toNanos(interval);
    }

    void attempted(long now, int interval, boolean owned, int world)
    {
        lastAttempt = now;
        lastOwned = owned;
        lastWorld = world;
    }
}
