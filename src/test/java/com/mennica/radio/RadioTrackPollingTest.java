package com.mennica.radio;

import org.junit.Test;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

public class RadioTrackPollingTest
{
    private static long seconds(long value) { return TimeUnit.SECONDS.toNanos(value); }

    @Test public void initialOrReenabledPollIsImmediate() {
        assertTrue(RadioTrackPolling.isDue(0, RadioTrackPolling.NEVER, false));
        assertTrue(RadioTrackPolling.isDue(0, RadioTrackPolling.NEVER, true));
    }

    @Test public void activeAndEmptyQueueIntervalsAreIndependent() {
        assertFalse(RadioTrackPolling.isDue(seconds(104), seconds(100), false));
        assertTrue(RadioTrackPolling.isDue(seconds(105), seconds(100), false));
        assertFalse(RadioTrackPolling.isDue(seconds(114), seconds(100), true));
        assertTrue(RadioTrackPolling.isDue(seconds(115), seconds(100), true));
    }

    @Test public void steadyStateRequestCounts() {
        assertEquals(12, count(false));
        assertEquals(4, count(true));
    }

    private int count(boolean empty) {
        int count = 0;
        long last = RadioTrackPolling.NEVER;
        for (int i = 0; i < 60; i++) {
            long now = seconds(i);
            if (RadioTrackPolling.isDue(now, last, empty)) { count++; last = now; }
        }
        return count;
    }
}
