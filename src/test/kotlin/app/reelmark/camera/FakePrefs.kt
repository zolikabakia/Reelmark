package app.reelmark.camera

import android.content.SharedPreferences

/** An in-memory SharedPreferences for JVM unit tests. Like the real one, reading a key with the
 *  wrong type throws ClassCastException rather than quietly giving the default (#94). Open, so a
 *  test can make one call fail or count. */
open class FakePrefs : SharedPreferences {
    val map = HashMap<String, Any>()

    private inline fun <reified T> get(k: String, d: T): T {
        val v = map[k] ?: return d
        if (v !is T)
            throw ClassCastException("$k is a ${v.javaClass.simpleName}, read as ${T::class.java.simpleName}")
        return v
    }

    override fun getAll(): Map<String, *> = HashMap(map)
    override fun getString(k: String, d: String?): String? = get(k, d)
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(k: String, d: Set<String>?): Set<String>? = get<Set<*>?>(k, d) as Set<String>?
    override fun getInt(k: String, d: Int): Int = get(k, d)
    override fun getLong(k: String, d: Long): Long = get(k, d)
    override fun getFloat(k: String, d: Float): Float = get(k, d)
    override fun getBoolean(k: String, d: Boolean): Boolean = get(k, d)
    override fun contains(k: String) = map.containsKey(k)
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        val put = HashMap<String, Any?>()
        var clear = false

        private fun set(k: String, v: Any?): SharedPreferences.Editor {
            put[k] = v
            return this
        }

        override fun putString(k: String, v: String?) = set(k, v)
        override fun putStringSet(k: String, v: Set<String>?) = set(k, v)
        override fun putInt(k: String, v: Int) = set(k, v)
        override fun putLong(k: String, v: Long) = set(k, v)
        override fun putFloat(k: String, v: Float) = set(k, v)
        override fun putBoolean(k: String, v: Boolean) = set(k, v)
        override fun remove(k: String) = set(k, null)

        override fun clear(): SharedPreferences.Editor {
            clear = true
            return this
        }

        override fun commit(): Boolean {
            apply()
            return true
        }

        override fun apply() {
            synchronized(this@FakePrefs) {
                if (clear) map.clear()
                for ((k, v) in put) {
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
    }
}
