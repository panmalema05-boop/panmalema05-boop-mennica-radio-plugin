package com.mennica.radio;

import org.junit.Test;
import static org.junit.Assert.*;

public class RadioPollingDemandTest
{
    @Test public void radioFeedsRequireAUsableChatChannel()
    {
        assertFalse(RadioPollingDemand.radioEvents(false, false, false));
        assertTrue(RadioPollingDemand.radioEvents(true, false, false));
        assertTrue(RadioPollingDemand.radioEvents(false, true, false));
        assertTrue(RadioPollingDemand.radioEvents(false, false, true));
        assertFalse(RadioPollingDemand.privateOrClan(false, false));
        assertTrue(RadioPollingDemand.privateOrClan(true, false));
        assertTrue(RadioPollingDemand.privateOrClan(false, true));
    }

    @Test public void trackTitleStillWorksWithoutPersonalRadioWhenClanChatEnabled()
    {
        assertTrue(RadioPollingDemand.currentTrack(true, true, false, false, false));
        assertFalse(RadioPollingDemand.currentTrack(true, false, false, true, true));
        assertFalse(RadioPollingDemand.currentTrack(false, true, false, true, true));
    }

    @Test public void activeListenerKeepsEachOverlayFeatureIndependently()
    {
        assertTrue(RadioPollingDemand.currentTrack(true, false, true, false, false));
        assertTrue(RadioPollingDemand.currentTrack(false, false, true, true, false));
        assertTrue(RadioPollingDemand.currentTrack(false, false, true, false, true));
        assertFalse(RadioPollingDemand.currentTrack(false, true, true, false, false));
    }

    @Test public void globalTrackAloneNeverAcceleratesInactivePairingStatus()
    {
        assertFalse(RadioPollingDemand.fastPairingStatus(false, true, true));
        assertFalse(RadioPollingDemand.fastPairingStatus(true, false, true));
        assertFalse(RadioPollingDemand.fastPairingStatus(true, true, false));
        assertTrue(RadioPollingDemand.fastPairingStatus(true, true, true));
    }

    @Test public void disabledDisplayStillKeepsSlowRevocationAndNicknamePoll()
    {
        RadioPairingStatusCadence cadence = new RadioPairingStatusCadence();
        int n = 0;
        for (int i = 0; i < 60; i++) {
            long now = java.util.concurrent.TimeUnit.SECONDS.toNanos(i);
            boolean fast = RadioPollingDemand.fastPairingStatus(true, false, true);
            if (cadence.isDue(now, "token", "Nick", fast)) {
                cadence.attempted(now, "token", "Nick", fast);
                n++;
            }
        }
        assertEquals(4, n);
    }
    @Test public void idleSnapshotCoalescesOffsetCadences()
    {
        RadioPairingStatusCadence status = new RadioPairingStatusCadence();
        status.attempted(0, "token", "Nick", false);
        long trackLast = java.util.concurrent.TimeUnit.SECONDS.toNanos(7);
        int requests = 0;
        for (int i = 8; i < 68; i++) {
            long now = java.util.concurrent.TimeUnit.SECONDS.toNanos(i);
            boolean sd = status.isDue(now, "token", "Nick", false);
            boolean td = RadioTrackPolling.isDue(now, trackLast, true);
            if (!sd && !td) continue;
            requests++;
            if (sd || RadioPollingDemand.coalesceStatus(false, true, td, false))
                status.attempted(now, "token", "Nick", false);
            if (td || RadioPollingDemand.coalesceTrack(false, true, sd, false))
                trackLast = now;
        }
        assertEquals(4, requests);
    }

    @Test public void fastTrackDoesNotAccelerateSlowStatus()
    {
        assertFalse(RadioPollingDemand.coalesceStatus(false, false, true, false));
        assertFalse(RadioPollingDemand.coalesceTrack(true, true, true, false));
        assertTrue(RadioPollingDemand.coalesceStatus(true, false, true, false));
        assertTrue(RadioPollingDemand.coalesceTrack(false, true, true, false));
    }
}
