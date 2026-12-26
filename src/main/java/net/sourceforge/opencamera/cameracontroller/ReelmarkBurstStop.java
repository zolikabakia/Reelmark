package net.sourceforge.opencamera.cameracontroller;

/** Reelmark (1.4.6, #584; 1.4.9, #596): whether a stop was asked for since the press that asked for a continuous burst
 *  began, pure so its life can be unit-tested. The press clears it when it begins (PhotoMode, before Preview's autofocus);
 *  stopContinuousBurst sets it; the burst runs at its start only if it is clear (ReelmarkBurstClock.startRunning).
 *  1.4.6 cleared it at the top of takePicture, which Preview calls after its autofocus, so a stop that came during the
 *  focus was wiped and the burst then ran on to its most. Not part of upstream Open Camera; listed in ATTRIBUTION.md. */
public final class ReelmarkBurstStop {
    private volatile boolean asked;

    /** The press that asks for a burst begins: no stop asked yet. */
    public void begin() {
        asked = false;
    }

    /** A stop is asked for (before or after the burst has started). */
    public void stop() {
        asked = true;
    }

    public boolean asked() {
        return asked;
    }
}
