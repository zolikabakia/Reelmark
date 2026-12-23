package app.reelmark.camera

/** Whether the prepared take has a proxy, as the press sees it (#215, #230, #236, #246). The newest
 *  request (the UI thread's prepare) and a finished slot (the recorder thread) both change it;
 *  each change reads and writes under one lock, so a slot finishing at the moment a new request
 *  is made can never leave a flag that differs from the newest request's choice. Unit-tested,
 *  with a two-thread stress test. */
class ProxyFlag {
    private var wantedProxy: Boolean? = null
    private var value: Boolean? = null

    /** A take with [proxy] is asked for: until one is prepared for it, a different flag is gone. */
    @Synchronized
    fun request(proxy: Boolean) {
        wantedProxy = proxy
        value = TakeProxy.whilePreparing(value, proxy)
    }

    /** A slot built with [slotProxy] (null: no slot) finished, [hasProxy] if its proxy was
     *  prepared: published only if it matches the newest request. */
    @Synchronized
    fun publish(slotProxy: Boolean?, hasProxy: Boolean) {
        value = if (slotProxy == null) null else TakeProxy.published(slotProxy, hasProxy, wantedProxy)
    }

    /** What the press goes by (null: the setting). */
    val current: Boolean?
        @Synchronized get() = value
}
