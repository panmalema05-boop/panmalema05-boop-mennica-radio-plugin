package com.mennica.radio;

import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public class RadioEventPollingTest
{
    private static long sec(long n) { return TimeUnit.SECONDS.toNanos(n); }

    @Test public void initialAndReenabledFeedsBootstrapImmediately()
    {
        RadioEventPolling p = new RadioEventPolling(false);
        assertTrue(p.isDue(0, false));
        p.attempted(0);
        assertFalse(p.isDue(sec(1), false));
        p.reset();
        assertTrue(p.isDue(sec(1), false));
    }

    @Test public void idleAndActiveRadioUseThirtyAndFifteenSeconds()
    {
        RadioEventPolling p = new RadioEventPolling(false);
        p.attempted(0);
        assertFalse(p.isDue(sec(29), false));
        assertTrue(p.isDue(sec(30), false));
        assertFalse(p.isDue(sec(14), true));
        assertTrue(p.isDue(sec(15), true));
    }

    @Test public void aNewEventKeepsRadioFeedFastForOneMinute()
    {
        RadioEventPolling p = new RadioEventPolling(false);
        p.attempted(0);
        p.received(sec(1), 1);
        assertEquals(15, p.intervalSeconds(sec(60), false));
        assertEquals(30, p.intervalSeconds(sec(61), false));
        p.received(sec(30), 0);
        assertEquals(30, p.intervalSeconds(sec(61), false));
    }

    @Test public void discordDoesNotPollMoreOftenBecauseRadioIsPlaying()
    {
        RadioEventPolling p = new RadioEventPolling(true);
        p.attempted(0);
        p.received(sec(1), 1);
        assertFalse(p.isDue(sec(59), true));
        assertTrue(p.isDue(sec(60), true));
    }

    @Test public void fullPagesCatchUpAndFailedCatchUpReturnsToNormalCadence()
    {
        for (boolean discord : new boolean[] {false, true}) {
            RadioEventPolling p = new RadioEventPolling(discord);
            p.attempted(0);
            p.received(sec(1), 50);
            assertFalse(p.isDue(sec(4), false));
            assertTrue(p.isDue(sec(5), false));
            p.attempted(sec(5));
            assertFalse(p.isDue(sec(10), false));
            p.received(sec(6), 49);
            assertEquals(discord ? 60 : 15, p.intervalSeconds(sec(7), false));
        }
    }

    @Test public void modeledSteadyRequestCounts()
    {
        assertEquals(2, count(false, false));
        assertEquals(4, count(false, true));
        assertEquals(1, count(true, false));
        assertEquals(1, count(true, true));
        assertEquals(5, 2 * count(false, false) + count(true, false));
        assertEquals(9, 2 * count(false, true) + count(true, true));
    }

    private static int count(boolean discord, boolean active)
    {
        RadioEventPolling p = new RadioEventPolling(discord);
        int n = 0;
        for (int i = 0; i < 60; i++) {
            if (p.isDue(sec(i), active)) {
                p.attempted(sec(i));
                p.received(sec(i), 0);
                n++;
            }
        }
        return n;
    }
}
