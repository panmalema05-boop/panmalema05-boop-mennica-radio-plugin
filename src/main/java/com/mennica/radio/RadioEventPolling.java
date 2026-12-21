package com.mennica.radio;

import java.util.concurrent.TimeUnit;

/** Independent cursors retain their old API; only actual attempts advance cadence. */
final class RadioEventPolling
{
    private static final long NEVER = Long.MIN_VALUE;
    private final boolean discord;
    private long lastAttempt = NEVER;
    // The scheduler reads these; only the completed HTTP callback updates them.
    private volatile long lastNonempty = NEVER;
    private volatile boolean backlog;

    RadioEventPolling(boolean discord)
    {
        this.discord = discord;
    }

    int intervalSeconds(long now, boolean radioActive)
    {
        if (backlog) return 5;
        if (discord) return 60;
        long recent = lastNonempty;
        boolean recentlyActive = recent != NEVER && now - recent < TimeUnit.SECONDS.toNanos(60);
        return radioActive || recentlyActive ? 15 : 30;
    }

    boolean isDue(long now, boolean radioActive)
    {
        return lastAttempt == NEVER
            || now - lastAttempt >= TimeUnit.SECONDS.toNanos(intervalSeconds(now, radioActive));
    }

    void attempted(long now)
    {
        lastAttempt = now;
        // Don't keep retrying every five seconds after a failed catch-up.
        backlog = false;
    }

    void received(long now, int eventCount)
    {
        if (eventCount > 0) lastNonempty = now;
        backlog = eventCount >= 50; // The deployed A11 feeds limit a page to 50.
    }

    void reset()
    {
        lastAttempt = NEVER;
        lastNonempty = NEVER;
        backlog = false;
    }
}
