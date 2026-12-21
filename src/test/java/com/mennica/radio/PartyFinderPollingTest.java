package com.mennica.radio;

import org.junit.Test;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public class PartyFinderPollingTest
{
    private static long sec(long n) { return TimeUnit.SECONDS.toNanos(n); }

    @Test public void hiddenInactiveAndNoNotificationsNeverPoll()
    {
        assertEquals(0, PartyFinderPolling.intervalSeconds(false, false, false, 20));
        assertEquals(0, count(0, false));
    }

    @Test public void openPanelAndMembershipAreIndependentOfNotifications()
    {
        assertEquals(5, PartyFinderPolling.intervalSeconds(true, false, false, 20));
        assertEquals(5, PartyFinderPolling.intervalSeconds(true, true, false, 20));
        assertEquals(10, PartyFinderPolling.intervalSeconds(false, true, false, 20));
        assertEquals(12, count(5, true));
        assertEquals(6, count(10, true));
    }

    @Test public void backgroundNotificationsKeepConfiguredCadenceDivisible()
    {
        assertEquals(10, PartyFinderPolling.intervalSeconds(false, false, true, 20));
        assertEquals(15, PartyFinderPolling.intervalSeconds(false, false, true, 30));
        assertEquals(5, PartyFinderPolling.intervalSeconds(false, false, true, 5));
        assertEquals(5, PartyFinderPolling.intervalSeconds(false, false, true, 17));
        assertEquals(6, count(10, false));
        assertEquals(4, count(15, false));
    }

    @Test public void resumingIdleIsImmediateAndOpeningPanelReusesFreshData()
    {
        PartyFinderPolling p = new PartyFinderPolling();
        assertFalse(p.isDue(0, 0, false, 0));
        assertTrue(p.isDue(sec(1), 15, false, 0));
        p.attempted(sec(1), 15, false, 0);
        assertFalse(p.isDue(sec(2), 5, false, 0));
        assertTrue(p.isDue(sec(6), 5, false, 0));
        assertFalse(p.isDue(sec(7), 0, false, 0));
        assertTrue(p.isDue(sec(8), 5, false, 0));
    }

    @Test public void ownerWorldChangesAndPrivacyRedactionBypassInterval()
    {
        PartyFinderPolling p = new PartyFinderPolling();
        p.attempted(0, 10, true, 330);
        assertFalse(p.isDue(sec(1), 10, true, 330));
        assertTrue(p.isDue(sec(1), 10, true, 331));
        assertTrue(p.isDue(sec(1), 10, true, 0));
        p.attempted(sec(1), 10, true, 0);
        assertFalse(p.isDue(sec(2), 10, true, 0));
    }

    @Test public void ownerRetryRemainsInsideLeaseInSteadySchedulerModel()
    {
        PartyFinderPolling p = new PartyFinderPolling();
        p.attempted(0, 10, true, 330);
        assertTrue(p.isDue(sec(10), 10, true, 330));
        p.attempted(sec(10), 10, true, 330);
        assertTrue(p.isDue(sec(20), 10, true, 330));
        assertFalse(p.isDue(sec(19), 10, true, 330));
    }

    private static int count(int interval, boolean owner)
    {
        PartyFinderPolling p = new PartyFinderPolling();
        int n = 0;
        for (int i = 0; i < 60; i++) {
            if (p.isDue(sec(i), interval, owner, 330)) {
                p.attempted(sec(i), interval, owner, 330);
                n++;
            }
        }
        return n;
    }
}
