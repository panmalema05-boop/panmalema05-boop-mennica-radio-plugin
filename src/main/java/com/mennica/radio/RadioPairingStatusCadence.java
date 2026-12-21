package com.mennica.radio;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** Scheduler-owned cadence for the existing paired-browser status endpoint. */
final class RadioPairingStatusCadence
{
    private long lastAttempt = Long.MIN_VALUE;
    private String lastToken;
    private String lastNick;
    private boolean lastFast;

    void reset()
    {
        lastAttempt = Long.MIN_VALUE;
        lastToken = null;
        lastNick = null;
        lastFast = false;
    }

    boolean isDue(long now, String token, String nick, boolean fast)
    {
        return lastAttempt == Long.MIN_VALUE
            || !Objects.equals(lastToken, token)
            || !Objects.equals(lastNick, nick)
            || lastFast != fast
            || now - lastAttempt >= TimeUnit.SECONDS.toNanos(fast ? 5 : 15);
    }

    void attempted(long now, String token, String nick, boolean fast)
    {
        lastAttempt = now;
        lastToken = token;
        lastNick = nick;
        lastFast = fast;
    }
}
