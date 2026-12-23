package app.reelmark.camera

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager

/** The phone's own microphones (built-in only: Reelmark records offline sound sources). */
internal object Microphones {
    fun builtIn(c: Context): List<AudioDeviceInfo> {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        return am.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
    }

    /** The microphone saved under [id] / [address], or null for automatic.
     *  The address is matched first: device ids change after a reboot (#54). */
    fun find(c: Context, id: String?, address: String?): AudioDeviceInfo? {
        if (id.isNullOrEmpty())
            return null
        val mics = builtIn(c)
        if (!address.isNullOrEmpty())
            mics.firstOrNull { it.address == address }?.let { return it }
        return mics.firstOrNull { it.id.toString() == id }
    }

    /** The microphone chosen in Settings, or null for automatic. */
    fun chosen(c: Context): AudioDeviceInfo? = find(c, Prefs.str(Prefs.MIC), Prefs.str(Prefs.MIC_ADDR))

    fun label(d: AudioDeviceInfo, index: Int): String {
        val addr = d.address
        return "Built-in microphone ${index + 1}" + if (!addr.isNullOrEmpty()) " ($addr)" else ""
    }
}
