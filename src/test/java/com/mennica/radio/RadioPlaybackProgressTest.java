package com.mennica.radio;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class RadioPlaybackProgressTest
{
    private static final long RECEIVED = 100000L;
    private static final float TOLERANCE = 0.00001F;

    @Test public void continuesSmoothlyBetweenFifteenSecondHeartbeatsAndFiveSecondPolls()
    {
        for (int i = 0; i <= 20; i++)
            assertEquals((20F + i) / 100F, RadioPlaybackProgress.fraction(100, 20, true, RECEIVED, RECEIVED + 1000L * i), TOLERANCE);
    }

    @Test public void staleReportsFreezeAfterThirtySecondsAndNeverExceedDuration()
    {
        assertEquals(.5F, RadioPlaybackProgress.fraction(100, 20, true, RECEIVED, RECEIVED + 30000L), TOLERANCE);
        assertEquals(.5F, RadioPlaybackProgress.fraction(100, 20, true, RECEIVED, RECEIVED + 90000L), TOLERANCE);
        assertEquals(1F, RadioPlaybackProgress.fraction(100, 95, true, RECEIVED, RECEIVED + 10000L), TOLERANCE);
    }

    @Test public void pausedMissingFutureOrInvalidTelemetryDoesNotInventProgress()
    {
        assertEquals(.2F, RadioPlaybackProgress.fraction(100, 20, false, RECEIVED, RECEIVED + 15000L), TOLERANCE);
        assertEquals(.2F, RadioPlaybackProgress.fraction(100, 20, true, 0L, RECEIVED), TOLERANCE);
        assertEquals(.2F, RadioPlaybackProgress.fraction(100, 20, true, RECEIVED, RECEIVED - 5000L), TOLERANCE);
        assertEquals(0F, RadioPlaybackProgress.fraction(0, 20, true, RECEIVED, RECEIVED), TOLERANCE);
        assertEquals(0F, RadioPlaybackProgress.fraction(100, Double.NaN, true, RECEIVED, RECEIVED), TOLERANCE);
    }
}
