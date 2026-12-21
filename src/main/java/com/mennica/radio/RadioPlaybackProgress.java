package com.mennica.radio;

/** Local playback progress interpolation; no I/O or RuneLite dependencies. */
final class RadioPlaybackProgress
{
    // 15-second browser heartbeat, 5-second active track poll and 10 seconds of tolerance.
    private static final double MAX_EXTRAPOLATION_SECONDS = 30D;

    private RadioPlaybackProgress() {}

    static float fraction(double duration, double position, boolean playing, long updatedAt, long now)
    {
        if (!Double.isFinite(duration) || duration <= 0D || !Double.isFinite(position)) return 0F;
        if (playing && updatedAt > 0L)
        {
            double elapsed = Math.max(0D, ((double) now - updatedAt) / 1000D);
            position += Math.min(MAX_EXTRAPOLATION_SECONDS, elapsed);
        }
        return (float) Math.max(0D, Math.min(1D, position / duration));
    }
}
