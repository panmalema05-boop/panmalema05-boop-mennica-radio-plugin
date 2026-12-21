package com.mennica.radio;

import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public class RadioPairingStatusCadenceTest
{
    private static long sec(long n) { return TimeUnit.SECONDS.toNanos(n); }

    @Test public void initialAndResetAreImmediatelyDue()
    {
        RadioPairingStatusCadence c = new RadioPairingStatusCadence();
        assertTrue(c.isDue(0, "token", "Nick", false));
        c.attempted(0, "token", "Nick", false);
        assertFalse(c.isDue(sec(1), "token", "Nick", false));
        c.reset();
        assertTrue(c.isDue(sec(1), "token", "Nick", false));
    }

    @Test public void unchangedPairingUsesFifteenSecondsIdleAndFiveActive()
    {
        RadioPairingStatusCadence c = new RadioPairingStatusCadence();
        c.attempted(0, "token", "Nick", false);
        assertFalse(c.isDue(sec(14), "token", "Nick", false));
        assertTrue(c.isDue(sec(15), "token", "Nick", false));
        c.attempted(0, "token", "Nick", true);
        assertFalse(c.isDue(sec(4), "token", "Nick", true));
        assertTrue(c.isDue(sec(5), "token", "Nick", true));
    }

    @Test public void tokenNickAndPlaybackModeChangesBypassWait()
    {
        RadioPairingStatusCadence c = new RadioPairingStatusCadence();
        c.attempted(0, "tokenA", "Nick", false);
        assertTrue(c.isDue(sec(1), "tokenB", "Nick", false));
        assertTrue(c.isDue(sec(1), "tokenA", "New nick", false));
        assertTrue(c.isDue(sec(1), "tokenA", "", false));
        assertTrue(c.isDue(sec(1), "tokenA", "Nick", true));
        c.attempted(sec(1), "tokenA", "Nick", true);
        assertTrue(c.isDue(sec(2), "tokenA", "Nick", false));
    }

    @Test public void sameAttemptIsThrottledEvenWithoutSuccessfulResponse()
    {
        RadioPairingStatusCadence c = new RadioPairingStatusCadence();
        c.attempted(0, "token", "Nick", false);
        for (int i = 1; i < 15; i++) assertFalse(c.isDue(sec(i), "token", "Nick", false));
        assertTrue(c.isDue(sec(15), "token", "Nick", false));
    }

    @Test public void steadyStateRequestCounts()
    {
        assertEquals(4, count(false));
        assertEquals(12, count(true));
    }

    private static int count(boolean fast)
    {
        RadioPairingStatusCadence c = new RadioPairingStatusCadence();
        int count = 0;
        for (int i = 0; i < 60; i++) if (c.isDue(sec(i), "token", "Nick", fast))
        {
            count++;
            c.attempted(sec(i), "token", "Nick", fast);
        }
        return count;
    }
}
