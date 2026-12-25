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

    /** The box on the overlay's canvas, into [out] (left, top, right, bottom); with Reelmark's zoom [zoom] the box
     *  is scaled about the centre of the [fullW] x [fullH] view, as the picture is (1.3.2, #507). */
    fun onCanvas(face: FaceRects, offX: Float, offY: Float, out: FloatArray, fullW: Float = 0f, fullH: Float = 0f, zoom: Float = 1f): FloatArray {
        val v = face.view
        val z = maxOf(1f, zoom)
        val cx = fullW / 2
        val cy = fullH / 2
        out[0] = cx + (v[0] - cx) * z - offX
        out[1] = cy + (v[1] - cy) * z - offY
        out[2] = cx + (v[2] - cx) * z - offX
        out[3] = cy + (v[3] - cy) * z - offY
        return out
    }
}
