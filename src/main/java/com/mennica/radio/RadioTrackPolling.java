package com.mennica.radio;

import java.util.concurrent.TimeUnit;

/** Pure monotonic cadence; only a known empty queue uses the slower interval. */
final class RadioTrackPolling
{
    static final long NEVER = Long.MIN_VALUE;
    private RadioTrackPolling() {}

    static boolean isDue(long now, long lastAttempt, boolean emptyQueue)
    {
        return lastAttempt == NEVER || now - lastAttempt >= TimeUnit.SECONDS.toNanos(emptyQueue ? 15 : 5);
    }
}
