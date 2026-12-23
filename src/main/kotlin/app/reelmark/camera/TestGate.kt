package app.reelmark.camera

/** When a test asked for at launch (record test, self-test, screenshot) may start (#227, #235).
 *  Not while the screen is being rebuilt for the other bit depth, not while the codec decision
 *  waits for the encoder list, and not while the recording pipeline is still starting: each of
 *  those can rebuild the screen or the session, and a test started before would be lost. A
 *  pipeline that failed doesn't hold a test (it reports the failure). Pure; unit-tested. */
internal object TestGate {
    fun canStart(rebuilding: Boolean, codecWaiting: Boolean, pipelineOk: Boolean, pipelineFailed: Boolean,
                 cameraOpen: Boolean = true): Boolean =
            // and the camera still open: the first prepare may reopen it (HLG10 asked for, #205),
            // and a test started then would press with no camera (#243)
            cameraOpen && !rebuilding && !codecWaiting && (pipelineOk || pipelineFailed)
}
