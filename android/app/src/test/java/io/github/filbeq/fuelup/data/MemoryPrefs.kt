package io.github.filbeq.fuelup.data

import android.content.SharedPreferences

/** SharedPreferences kept in memory, for tests that also save (no listeners). */
internal class MemoryPrefs(initial: Map<String, Any?> = emptyMap()) : SharedPreferences {
    private val values = HashMap(initial)

    @Synchronized override fun getAll(): Map<String, *> = HashMap(values)
    @Synchronized override fun getString(key: String, defValue: String?): String? = values[key] as String? ?: defValue
    @Suppress("UNCHECKED_CAST")
    @Synchronized override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? =
        values[key] as Set<String>? ?: defValues
    @Synchronized override fun getInt(key: String, defValue: Int): Int = values[key] as Int? ?: defValue
    @Synchronized override fun getLong(key: String, defValue: Long): Long = values[key] as Long? ?: defValue
    @Synchronized override fun getFloat(key: String, defValue: Float): Float = values[key] as Float? ?: defValue
    @Synchronized override fun getBoolean(key: String, defValue: Boolean): Boolean = values[key] as Boolean? ?: defValue
    @Synchronized override fun contains(key: String): Boolean = key in values
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val changes = HashMap<String, Any?>()
        private var clear = false

        override fun putString(key: String, value: String?) = apply { changes[key] = value }
        override fun putStringSet(key: String, values: Set<String>?) = apply { changes[key] = values }
        override fun putInt(key: String, value: Int) = apply { changes[key] = value }
        override fun putLong(key: String, value: Long) = apply { changes[key] = value }
        override fun putFloat(key: String, value: Float) = apply { changes[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        override fun remove(key: String) = apply { changes[key] = null }
        override fun clear() = apply { clear = true }
        override fun commit(): Boolean {
            synchronized(this@MemoryPrefs) {
                if (clear) values.clear()
                for ((key, value) in changes) if (value == null) values.remove(key) else values[key] = value
            }
            return true
        }
        override fun apply() {
            commit()
        }
    }
}
