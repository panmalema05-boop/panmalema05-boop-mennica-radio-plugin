package com.mennica.radio;
import java.util.concurrent.TimeUnit;

/** Signal coalescing and periodic cursor reconciliation; no application heartbeat. */
final class NotificationPushCadence
{
    private long last = Long.MIN_VALUE;
    private boolean dirty = true;
    synchronized void invalidate() { dirty = true; }
    synchronized void reset() { last = Long.MIN_VALUE; dirty = true; }
    synchronized boolean isDue(long now, boolean backlog) {
        return last == Long.MIN_VALUE || now-last >= TimeUnit.SECONDS.toNanos(dirty || backlog ? 5 : 120);
    }
    synchronized void attempted(long now) { last=now; dirty=false; }
}
