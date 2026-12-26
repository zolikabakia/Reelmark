package net.sourceforge.opencamera.cameracontroller;

/** Reelmark (1.4.4, #572; 1.4.5, #580; 1.4.6, #584): the continuous burst's capture clock and start rule, pure so they
 *  can be unit-tested. A capture's slot is the last slot plus the interval, so a runnable that fires a little late is
 *  caught up on; only when it fired more than 1.5 intervals after the last slot (a real wait, for the save queue or the
 *  camera) is the slot the fire time. The next capture is posted for one interval after the slot. So the captures keep a
 *  steady rate (neither building a request nor the handler's lateness stretches the interval), and after a wait the next
 *  capture still comes a whole interval later, never bunched up with the one that waited. Not part of upstream Open
 *  Camera; listed in ATTRIBUTION.md. */
public final class ReelmarkBurstClock {
    private ReelmarkBurstClock() {
    }

    /** This capture's slot (1.4.5, #580): the last slot + the interval, so a runnable that fires a little late (the
     *  handler's lateness) is caught up on by the next wait; but when it fired more than 1.5 intervals after the last slot
     *  (a real wait, for the save queue or the camera), the fire time, so the next capture still comes a whole interval
     *  later and two never bunch up. (1.4.4 took max(last + interval, fired): the fire time nearly every time, so small
     *  delays added up and the rate sat under the rate set.) */
    public static long slot(long lastSlot, long intervalMs, long firedMs) {
        return firedMs > lastSlot + intervalMs * 3 / 2 ? firedMs : lastSlot + intervalMs;
    }

    /** Whether a continuous burst runs when it starts (1.4.6, #584): not when a stop was asked for since its picture was
     *  requested ([stopAskedSinceRequest]: a stop during the precapture or the focus, before the burst had started, did
     *  nothing, and the burst then ran without end). It then takes its one last capture and completes. */
    public static boolean startRunning(boolean stopAskedSinceRequest) {
        return !stopAskedSinceRequest;
    }

    /** How long to wait (ms) from [nowMs] for the next capture, one interval after [slot]; never negative. */
    public static long delayToNext(long slot, long intervalMs, long nowMs) {
        return Math.max(0L, slot + intervalMs - nowMs);
    }
}
