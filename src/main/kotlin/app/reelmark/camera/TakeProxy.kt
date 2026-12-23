package app.reelmark.camera

/** Whether a take really has a proxy (#215). The recorder drops a proxy it can't prepare or
 *  start, so the press rule, the notes and the proxy's look go by the take, not by the Proxy
 *  setting. Pure; unit-tested. */
internal object TakeProxy {
    /** At the press: the prepared take's proxy ([prepared], null when nothing is prepared yet,
     *  then the recorder builds the take from the setting). */
    fun atPress(prepared: Boolean?, setting: Boolean): Boolean = prepared ?: setting

    /** What the press may go by while a take with [pendingProxy] is being prepared (#230): the
     *  prepared take ([prepared]) only if it has the same proxy choice; otherwise nothing (null),
     *  so the press goes by the setting, which the take being prepared is built from. */
    fun whilePreparing(prepared: Boolean?, pendingProxy: Boolean): Boolean? =
            if (prepared != null && prepared != pendingProxy) null else prepared

    /** What the recorder publishes when a slot is prepared (#236): whether it has a proxy
     *  ([hasProxy]), but only if it was built with the proxy choice of the newest request
     *  ([wantedProxy], null when none); a slot finished for an older request publishes nothing,
     *  so a press meanwhile goes by the setting, as the newer take will be built. */
    fun published(slotProxy: Boolean, hasProxy: Boolean, wantedProxy: Boolean?): Boolean? =
            if (wantedProxy == null || slotProxy == wantedProxy) hasProxy else null

    /** After the start: the take's notes must be rewritten without the proxy when the press
     *  counted on one ([atPress]) that then failed to start. */
    fun rewriteNotes(atPress: Boolean, started: Boolean): Boolean = atPress && !started
}
