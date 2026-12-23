package net.sourceforge.opencamera;

/** Reelmark change: from Open Camera, cut down for this fork. Open Camera's "take photo" widget activity is not
 *  part of this app, but the borrowed Preview still reads this flag at startup. It stays false.
 */
public final class TakePhoto {
    public static boolean TAKE_PHOTO;

    private TakePhoto() {
    }
}
