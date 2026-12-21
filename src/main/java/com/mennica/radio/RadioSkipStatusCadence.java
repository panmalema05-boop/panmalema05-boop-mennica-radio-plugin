package com.mennica.radio;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** Only an active paired listener who uses SKIP UI needs private vote reads. */
final class RadioSkipStatusCadence
{
    private long lastAttempt = Long.MIN_VALUE;
    private String lastToken;
    private String lastTrack;

    static boolean needed(boolean active, boolean controls, boolean counts)
    {
        return active && (controls || counts);
    }

    void reset()
    {
        lastAttempt = Long.MIN_VALUE;
        lastToken = null;
        lastTrack = null;
    }

    boolean isDue(long now, String token, String track)
    {
        return lastAttempt == Long.MIN_VALUE || !Objects.equals(lastToken, token)
            || !Objects.equals(lastTrack, track)
            || now - lastAttempt >= TimeUnit.SECONDS.toNanos(5);
    }

    void attempted(long now, String token, String track)
    {
        lastAttempt = now;
        lastToken = token;
        lastTrack = track;
    }
}
