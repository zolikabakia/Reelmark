package net.sourceforge.opencamera.cameracontroller;

import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CaptureResult;
import android.hardware.camera2.DngCreator;
import android.location.Location;
import android.media.Image;
import android.util.Log;

import net.sourceforge.opencamera.MyDebug;

import java.io.IOException;
import java.io.OutputStream;

/** Wrapper class to store DngCreator and Image.
 *  Reelmark change (#273): the RAW image, its capture result and the camera's characteristics
 *  are kept and handed to the app, which writes its own DNG (Reelmark's DngWriter); Android's
 *  DngCreator is only made if writeImage() is called, because its constructor refuses some
 *  cameras' metadata (the emulator's) before anything is written.
 */
public class RawImage {
    private static final String TAG = "RawImage";

    private DngCreator dngCreator;
    private final Image image;
    private final CameraCharacteristics characteristics; // Reelmark addition
    private final CaptureResult captureResult; // Reelmark addition
    private final int exifOrientation; // Reelmark addition
    private final Location location; // Reelmark addition

    public RawImage(CameraCharacteristics characteristics, CaptureResult captureResult, Image image, int exifOrientation, Location location) {
        this.characteristics = characteristics;
        this.captureResult = captureResult;
        this.image = image;
        this.exifOrientation = exifOrientation;
        this.location = location;
    }

    /** Reelmark addition: the RAW16 picture (RAW_SENSOR). */
    public Image getImage() {
        return image;
    }

    /** Reelmark addition: the camera's characteristics (black/white levels, colour matrices). */
    public CameraCharacteristics getCharacteristics() {
        return characteristics;
    }

    /** Reelmark addition: this frame's capture result (neutral point, dynamic black level). */
    public CaptureResult getCaptureResult() {
        return captureResult;
    }

    /** Reelmark addition: the EXIF orientation the engine worked out for this picture. */
    public int getExifOrientation() {
        return exifOrientation;
    }

    /** Writes the dng file to the supplied output.
     */
    public void writeImage(OutputStream dngOutput) throws IOException {
        if( MyDebug.LOG )
            Log.d(TAG, "writeImage");
        try {
            if( dngCreator == null ) {
                dngCreator = new DngCreator(characteristics, captureResult);
                dngCreator.setOrientation(exifOrientation);
                if( location != null )
                    dngCreator.setLocation(location);
            }
            dngCreator.writeImage(dngOutput, image);
        }
        catch(AssertionError e) {
            // have had AssertionError from OnePlus 5 on Google Play; rethrow as an IOException so it's handled
            // in the same way
            MyDebug.logStackTrace(TAG, "failed to write SNG image", e);
            throw new IOException();
        }
        catch(IllegalStateException | IllegalArgumentException e) { // Reelmark change: the constructor's refusal too
            // have had IllegalStateException from Galaxy Note 8 on Google Play; rethrow as an IOException so it's handled
            // in the same way
            MyDebug.logStackTrace(TAG, "failed to write SNG image", e);
            throw new IOException(e.getMessage());
        }
    }

    /** Closes the image. Must be called to free up resources when no longer needed. After calling
     *  this method, this object should not be used.
     */
    public void close() {
        if( MyDebug.LOG )
            Log.d(TAG, "close");
        image.close();
        if( dngCreator != null )
            dngCreator.close();
    }
}
