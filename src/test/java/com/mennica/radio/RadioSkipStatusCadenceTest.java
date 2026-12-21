package com.mennica.radio;

import java.util.concurrent.TimeUnit;
import org.junit.Test;
import static org.junit.Assert.*;

public class RadioSkipStatusCadenceTest
{
    private static long sec(long n) { return TimeUnit.SECONDS.toNanos(n); }

    @Test public void noReadForInactiveListenerOrDisabledFeatures()
    {
        assertFalse(RadioSkipStatusCadence.needed(false, true, true));
        assertFalse(RadioSkipStatusCadence.needed(false, false, false));
        assertFalse(RadioSkipStatusCadence.needed(true, false, false));
        assertTrue(RadioSkipStatusCadence.needed(true, true, false));
        assertTrue(RadioSkipStatusCadence.needed(true, false, true));
    }

    @Test public void changingTokenTrackOrResumingBypassesCadence()
    {
        RadioSkipStatusCadence c = new RadioSkipStatusCadence();
        assertTrue(c.isDue(0, "token", "track:1"));
        c.attempted(0, "token", "track:1");
        assertFalse(c.isDue(sec(4), "token", "track:1"));
        assertTrue(c.isDue(sec(5), "token", "track:1"));
        assertTrue(c.isDue(sec(1), "other", "track:1"));
        assertTrue(c.isDue(sec(1), "token", "track:2"));
        c.reset();
        assertTrue(c.isDue(sec(1), "token", "track:1"));
    }

    @Test public void steadyStateRequestsOnlyForActiveListener()
    {
        assertEquals(0, count(false, true, true));
        assertEquals(0, count(true, false, false));
        assertEquals(12, count(true, true, true));
    }

    private int count(boolean active, boolean controls, boolean counts)
    {
        RadioSkipStatusCadence c = new RadioSkipStatusCadence();
        int n = 0;
        for (int i = 0; i < 60; i++) {
            if (!RadioSkipStatusCadence.needed(active, controls, counts)) { c.reset(); continue; }
            if (c.isDue(sec(i), "token", "track")) { n++; c.attempted(sec(i), "token", "track"); }
        }
        return n;
    }
}
