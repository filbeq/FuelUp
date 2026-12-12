package io.github.filbeq.fuelup.data

import android.content.SharedPreferences

/** SharedPreferences holding fixed strings, for tests of the stores' `load()`. */
internal class ReadOnlyPrefs(private val values: Map<String, String>) : SharedPreferences {
    override fun getString(key: String, defValue: String?): String? = values[key] ?: defValue
    override fun contains(key: String): Boolean = key in values
    override fun getAll(): Map<String, *> = values
    override fun getStringSet(key: String, defValues: Set<String>?): Set<String>? = defValues
    override fun getInt(key: String, defValue: Int): Int = defValue
    override fun getLong(key: String, defValue: Long): Long = defValue
    override fun getFloat(key: String, defValue: Float): Float = defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = defValue
    override fun edit(): SharedPreferences.Editor = throw UnsupportedOperationException("read-only")
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
}
