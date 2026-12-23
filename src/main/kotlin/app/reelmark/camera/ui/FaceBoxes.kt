package app.reelmark.camera.ui

/** Where a detected face's box is drawn (#225). The engine keeps each face in the camera's
 *  -1000..1000 coordinates ([FaceRects.camera]) and maps it into the preview view's pixels
 *  ([FaceRects.view], the engine's `face.temp`, filled by `Preview.getFacesDetected()` with its
 *  camera-to-preview matrix: rotation, mirroring and the view's size). The overlay's canvas starts
 *  at the visible part of the picture, ([offX], [offY]) into the view, so the box is the view rect
 *  moved by that, as the focus marker is. Pure; unit-tested. */
internal object FaceBoxes {
    /** A face's two rects as left, top, right, bottom. */
    class FaceRects(val camera: IntArray, val view: IntArray)

    /** The box on the overlay's canvas, into [out] (left, top, right, bottom). */
    fun onCanvas(face: FaceRects, offX: Float, offY: Float, out: FloatArray): FloatArray {
        val v = face.view
        out[0] = v[0] - offX
        out[1] = v[1] - offY
        out[2] = v[2] - offX
        out[3] = v[3] - offY
        return out
    }
}
