package net.sourceforge.opencamera.cameracontroller;

/** Reelmark (1.4.4, #572): the continuous burst's capture clock, pure so it can be unit-tested. A capture's slot is the
 *  last slot plus the interval, or when its runnable fired if that is later (after a wait for the save queue or the
 *  camera); the next capture is posted for one interval after the slot. So the captures keep a steady rate (the time
 *  spent building a request doesn't stretch the interval), and after a wait the next capture still comes a whole
 *  interval later, never bunched up with the one that waited. Not part of upstream Open Camera; listed in
 *  ATTRIBUTION.md. */
public final class ReelmarkBurstClock {
    private ReelmarkBurstClock() {
    }

    /** This capture's slot: max(the last slot + the interval, when its runnable fired). */
    public static long slot(long lastSlot, long intervalMs, long firedMs) {
        return Math.max(lastSlot + intervalMs, firedMs);
    }

    /** How long to wait (ms) from [nowMs] for the next capture, one interval after [slot]; never negative. */
    public static long delayToNext(long slot, long intervalMs, long nowMs) {
        return Math.max(0L, slot + intervalMs - nowMs);
    }
}
