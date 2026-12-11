package ru.fotofinish.splittime.link

import android.content.SharedPreferences
import ru.fotofinish.splittime.protocol.DelayStore

/** Опора «@ts» в настройках приложения, те же ключи, что iOS пишет в UserDefaults. */
class PrefsDelayStore(private val prefs: SharedPreferences) : DelayStore {
    override fun long(key: String): Long? = if (prefs.contains(key)) prefs.getLong(key, 0L) else null
    override fun double(key: String): Double? = if (prefs.contains(key)) Double.fromBits(prefs.getLong(key, 0L)) else null
    override fun boolean(key: String): Boolean = prefs.getBoolean(key, false)
    override fun string(key: String): String? = prefs.getString(key, null)
    override fun putLong(key: String, value: Long) { prefs.edit().putLong(key, value).apply() }
    override fun putDouble(key: String, value: Double) { prefs.edit().putLong(key, value.toRawBits()).apply() }
    override fun putBoolean(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
    override fun putString(key: String, value: String) { prefs.edit().putString(key, value).apply() }
    override fun remove(key: String) { prefs.edit().remove(key).apply() }
}
